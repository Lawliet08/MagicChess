package baker

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Model file "MCM2" (little endian):
 *   bones:  u32 n, then {u8 len, name, i32 parent, f32 pivot[3]}
 *   meshes: u32 n, then {u8 len, name, f32 lo[3], f32 hi[3], u32 vcount, u32 icount, u8 indexBytes,
 *                         vertices (20 bytes each), indices}
 *   frags:  u32 n, then {u32 mesh, u32 bone, f32 centroid[3], f32 volume, f32 radius, u32 hull, f32 hull[3*hull]}
 *   seeds:  u32 n, then f32[3*n]
 *
 * Vertex (20 bytes): u16 pos[3] (normalised in lo..hi), u16 pad, i8 normal[3], i8 cavity,
 *                    u8 ao, u8 material, u8 weight0, u8 fresh, u8 bone0, u8 bone1, u16 pad.
 */
class ModelFile {
    val bones = ArrayList<Bone>()
    val meshes = ArrayList<Baked>()
    val frags = ArrayList<Pair<Int, Fragment>>()
    val seeds = ArrayList<V3>()

    fun write(file: File) {
        val out = ByteArrayOutputStream()
        fun buf(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
        fun u32(v: Int) = out.write(buf(4).putInt(v).array())
        fun f32(v: Float) = out.write(buf(4).putFloat(v).array())
        fun name(s: String) { val b = s.toByteArray(); out.write(b.size); out.write(b) }

        out.write("MCM2".toByteArray())
        u32(bones.size)
        for (b in bones) { name(b.name); u32(b.parent); f32(b.pivot.x.toFloat()); f32(b.pivot.y.toFloat()); f32(b.pivot.z.toFloat()) }
        u32(meshes.size)
        for (m in meshes) {
            name(m.name)
            val lo = FloatArray(3) { Float.MAX_VALUE }; val hi = FloatArray(3) { -Float.MAX_VALUE }
            for (i in 0 until m.nv) for (k in 0 until 3) { lo[k] = minOf(lo[k], m.pos[i * 3 + k]); hi[k] = maxOf(hi[k], m.pos[i * 3 + k]) }
            for (k in 0 until 3) if (hi[k] - lo[k] < 1e-5f) hi[k] = lo[k] + 1e-5f
            lo.forEach { f32(it) }; hi.forEach { f32(it) }
            u32(m.nv); u32(m.tris.size)
            val ib = if (m.nv < 65536) 2 else 4
            out.write(ib)
            val vb = buf(m.nv * 20)
            for (i in 0 until m.nv) {
                for (k in 0 until 3) vb.putShort(((m.pos[i * 3 + k] - lo[k]) / (hi[k] - lo[k]) * 65535f).roundToInt().coerceIn(0, 65535).toShort())
                vb.putShort(0)
                for (k in 0 until 3) vb.put((m.nrm[i * 3 + k] * 127f).roundToInt().coerceIn(-127, 127).toByte())
                vb.put((m.cav[i] * 127f).roundToInt().coerceIn(-127, 127).toByte())
                vb.put((m.ao[i] * 255f).roundToInt().coerceIn(0, 255).toByte())
                vb.put(m.mat[i].toByte())
                vb.put((m.w0[i] * 255f).roundToInt().coerceIn(0, 255).toByte())
                vb.put((m.fresh[i] * 255f).roundToInt().coerceIn(0, 255).toByte())
                vb.put(m.b0[i].toByte()); vb.put(m.b1[i].toByte()); vb.putShort(0)
            }
            out.write(vb.array())
            val ibuf = buf(m.tris.size * ib)
            for (t in m.tris) if (ib == 2) ibuf.putShort(t.toShort()) else ibuf.putInt(t)
            out.write(ibuf.array())
        }
        u32(frags.size)
        for ((mi, f) in frags) {
            u32(mi); u32(f.bone)
            f32(f.centroid.x.toFloat()); f32(f.centroid.y.toFloat()); f32(f.centroid.z.toFloat())
            f32(f.volume.toFloat()); f32(f.radius.toFloat())
            u32(f.hull.size)
            for (h in f.hull) { f32(h.x.toFloat()); f32(h.y.toFloat()); f32(h.z.toFloat()) }
        }
        u32(seeds.size)
        for (s in seeds) { f32(s.x.toFloat()); f32(s.y.toFloat()); f32(s.z.toFloat()) }
        file.parentFile.mkdirs()
        file.writeBytes(out.toByteArray())
    }
}
