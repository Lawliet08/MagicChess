package baker

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Tiny z-buffered software rasteriser used to review sculpts without a GPU. */
object Preview {
    class View(val yaw: Double, val pitch: Double = 12.0)

    fun render(
        file: File, pos: FloatArray, nrm: FloatArray, shade: FloatArray?, tris: IntArray,
        views: List<View>, size: Int = 520, focus: V3? = null, extent: Double? = null,
    ) {
        var lo = V3(1e9, 1e9, 1e9); var hi = V3(-1e9, -1e9, -1e9)
        for (i in 0 until pos.size / 3) {
            val p = V3(pos[i * 3].toDouble(), pos[i * 3 + 1].toDouble(), pos[i * 3 + 2].toDouble())
            lo = lo.min(p); hi = hi.max(p)
        }
        val c = focus ?: lo.lerp(hi, 0.5)
        val ext = extent ?: ((hi - lo).len() * 0.55)
        val img = BufferedImage(size * views.size, size, BufferedImage.TYPE_INT_RGB)
        for ((vi, view) in views.withIndex()) {
            val zb = DoubleArray(size * size) { -1e9 }
            val col = IntArray(size * size) { bg(it % size, it / size, size) }
            val cy = cos(Math.toRadians(view.yaw)); val sy = sin(Math.toRadians(view.yaw))
            val cp = cos(Math.toRadians(view.pitch)); val sp = sin(Math.toRadians(view.pitch))
            // camera looks along -Z' after rotating the model by yaw then pitch
            fun xf(x: Double, y: Double, z: Double): DoubleArray {
                val dx = x - c.x; val dy = y - c.y; val dz = z - c.z
                val rx = cy * dx + sy * dz
                val rz = -sy * dx + cy * dz
                val ry = cp * dy - sp * rz
                val rz2 = sp * dy + cp * rz
                return doubleArrayOf(rx, ry, rz2)
            }
            val sc = size / (2 * ext)
            val n = pos.size / 3
            val sx = DoubleArray(n); val syy = DoubleArray(n); val sz = DoubleArray(n)
            val wn = DoubleArray(n * 3)
            for (i in 0 until n) {
                val p = xf(pos[i * 3].toDouble(), pos[i * 3 + 1].toDouble(), pos[i * 3 + 2].toDouble())
                sx[i] = size / 2 + p[0] * sc; syy[i] = size / 2 - p[1] * sc; sz[i] = p[2]
                val q = xf(c.x + nrm[i * 3], c.y + nrm[i * 3 + 1], c.z + nrm[i * 3 + 2])
                wn[i * 3] = q[0]; wn[i * 3 + 1] = q[1]; wn[i * 3 + 2] = q[2]
            }
            val lx = -0.45; val ly = 0.65; val lz = 0.6
            val ll = sqrt(lx * lx + ly * ly + lz * lz)
            for (t in 0 until tris.size / 3) {
                val a = tris[t * 3]; val b = tris[t * 3 + 1]; val cc = tris[t * 3 + 2]
                val area = (sx[b] - sx[a]) * (syy[cc] - syy[a]) - (sx[cc] - sx[a]) * (syy[b] - syy[a])
                if (area >= 0) continue // back-facing (screen y is flipped)
                val minX = max(0, min(sx[a], min(sx[b], sx[cc])).toInt())
                val maxX = min(size - 1, max(sx[a], max(sx[b], sx[cc])).toInt() + 1)
                val minY = max(0, min(syy[a], min(syy[b], syy[cc])).toInt())
                val maxY = min(size - 1, max(syy[a], max(syy[b], syy[cc])).toInt() + 1)
                for (yy in minY..maxY) for (xx in minX..maxX) {
                    val px = xx + 0.5; val py = yy + 0.5
                    val w0 = ((sx[b] - px) * (syy[cc] - py) - (sx[cc] - px) * (syy[b] - py)) / area
                    val w1 = ((sx[cc] - px) * (syy[a] - py) - (sx[a] - px) * (syy[cc] - py)) / area
                    val w2 = 1 - w0 - w1
                    if (w0 < 0 || w1 < 0 || w2 < 0) continue
                    val z = w0 * sz[a] + w1 * sz[b] + w2 * sz[cc]
                    val id = yy * size + xx
                    if (z <= zb[id]) continue
                    zb[id] = z
                    var nx = w0 * wn[a * 3] + w1 * wn[b * 3] + w2 * wn[cc * 3]
                    var ny = w0 * wn[a * 3 + 1] + w1 * wn[b * 3 + 1] + w2 * wn[cc * 3 + 1]
                    var nz = w0 * wn[a * 3 + 2] + w1 * wn[b * 3 + 2] + w2 * wn[cc * 3 + 2]
                    val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-9)
                    nx /= nl; ny /= nl; nz /= nl
                    val diff = max(0.0, (nx * lx + ny * ly + nz * lz) / ll)
                    val rim = (1 - max(0.0, nz)).pow(3) * 0.35
                    val s = if (shade != null) {
                        w0 * shade[a * 3] + w1 * shade[b * 3] + w2 * shade[cc * 3]
                    } else 1.0
                    val tint = if (shade != null) doubleArrayOf(
                        w0 * shade[a * 3 + 1] + w1 * shade[b * 3 + 1] + w2 * shade[cc * 3 + 1],
                        w0 * shade[a * 3 + 2] + w1 * shade[b * 3 + 2] + w2 * shade[cc * 3 + 2],
                    ) else doubleArrayOf(0.0, 0.0)
                    val base = (0.18 + 0.82 * diff) * s + rim
                    val r = base * (0.86 + tint[0] * 0.3)
                    val g = base * (0.83 + tint[1] * 0.25)
                    val bl = base * (0.78 - tint[0] * 0.2)
                    col[id] = rgb(r, g, bl)
                }
            }
            for (yy in 0 until size) for (xx in 0 until size) img.setRGB(vi * size + xx, yy, col[yy * size + xx])
        }
        file.parentFile.mkdirs()
        ImageIO.write(img, "png", file)
    }

    private fun bg(x: Int, y: Int, s: Int): Int {
        val t = y.toDouble() / s
        return rgb(0.12 + 0.05 * t, 0.12 + 0.05 * t, 0.14 + 0.05 * t)
    }

    private fun rgb(r: Double, g: Double, b: Double): Int {
        fun c(v: Double) = (255 * clamp(v, 0.0, 1.0).pow(1 / 1.6)).toInt()
        return (c(r) shl 16) or (c(g) shl 8) or c(b)
    }
}
