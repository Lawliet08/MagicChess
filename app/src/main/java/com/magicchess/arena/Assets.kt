package com.magicchess.arena

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Opens a baked model file by name (e.g. "pawn.mcm"). */
fun interface AssetSource {
    fun open(name: String): InputStream
}

class BoneDef(val name: String, val parent: Int, val px: Float, val py: Float, val pz: Float)

/**
 * One baked mesh. Vertices keep the file's 20-byte GPU layout:
 * u16 pos[3] (normalised in lo..hi), u16 pad, i8 normal[3], i8 cavity, u8 ao, u8 material,
 * u8 weight0, u8 fresh, u8 bone0, u8 bone1, u16 pad.
 */
class MeshData(
    val name: String,
    val lo: FloatArray,
    val hi: FloatArray,
    val vcount: Int,
    val vertices: ByteBuffer,
    val indices: IntArray,
) {
    fun x(i: Int) = lo[0] + (vertices.getShort(i * STRIDE).toInt() and 0xFFFF) / 65535f * (hi[0] - lo[0])
    fun y(i: Int) = lo[1] + (vertices.getShort(i * STRIDE + 2).toInt() and 0xFFFF) / 65535f * (hi[1] - lo[1])
    fun z(i: Int) = lo[2] + (vertices.getShort(i * STRIDE + 4).toInt() and 0xFFFF) / 65535f * (hi[2] - lo[2])
    fun nx(i: Int) = vertices.get(i * STRIDE + 8) / 127f
    fun ny(i: Int) = vertices.get(i * STRIDE + 9) / 127f
    fun nz(i: Int) = vertices.get(i * STRIDE + 10) / 127f

    companion object {
        const val STRIDE = 20
    }
}

class FragDef(
    val mesh: Int,
    val bone: Int,
    val cx: Float, val cy: Float, val cz: Float,
    val volume: Float,
    val radius: Float,
    /** Hull points in rest space, xyz interleaved. */
    val hull: FloatArray,
)

class ModelData(
    val bones: List<BoneDef>,
    val meshes: List<MeshData>,
    val frags: List<FragDef>,
    val seeds: FloatArray,
) {
    fun mesh(name: String): MeshData = meshes.first { it.name == name }

    companion object {
        fun load(input: InputStream): ModelData {
            val bytes = input.use { it.readBytes() }
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4).also { b.get(it) }
            require(String(magic) == "MCM2") { "not a model file" }
            fun name(): String {
                val n = b.get().toInt() and 0xFF
                val s = ByteArray(n).also { b.get(it) }
                return String(s)
            }
            val bones = ArrayList<BoneDef>()
            repeat(b.int) { bones.add(BoneDef(name(), b.int, b.float, b.float, b.float)) }
            val meshes = ArrayList<MeshData>()
            repeat(b.int) {
                val nm = name()
                val lo = FloatArray(3) { b.float }
                val hi = FloatArray(3) { b.float }
                val nv = b.int
                val ni = b.int
                val ib = b.get().toInt()
                val vb = ByteBuffer.allocate(nv * MeshData.STRIDE).order(ByteOrder.LITTLE_ENDIAN)
                vb.put(bytes, b.position(), nv * MeshData.STRIDE).flip()
                b.position(b.position() + nv * MeshData.STRIDE)
                val idx = IntArray(ni)
                if (ib == 2) for (k in 0 until ni) idx[k] = b.short.toInt() and 0xFFFF
                else for (k in 0 until ni) idx[k] = b.int
                meshes.add(MeshData(nm, lo, hi, nv, vb, idx))
            }
            val frags = ArrayList<FragDef>()
            repeat(b.int) {
                val mi = b.int
                val bone = b.int
                val cx = b.float; val cy = b.float; val cz = b.float
                val vol = b.float
                val rad = b.float
                val nh = b.int
                val hull = FloatArray(nh * 3) { b.float }
                frags.add(FragDef(mi, bone, cx, cy, cz, vol, rad, hull))
            }
            val ns = b.int
            val seeds = FloatArray(ns * 3) { b.float }
            return ModelData(bones, meshes, frags, seeds)
        }
    }
}
