package com.magicchess.arena

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The static hall: board tiles, granite frame, braziers, broken columns and fallen rocks. */
class World(data: ModelData) {
    val tiles: MeshData
    val props: MeshData
    val pebbleIndex: Int
    val pieces: GpuModel
    val braziers = ArrayList<FloatArray>()
    /** (x, z, radius, strength) contact shadows for the floor shader. */
    val occluders = FloatArray(12 * 4)
    val frameHalf: Float

    init {
        val rnd = Random(1234)
        val light = (0 until 4).map { data.mesh("tileL$it") }
        val dark = (0 until 4).map { data.mesh("tileD$it") }
        val tm = MeshMerger("tiles")
        for (rank in 0 until 8) for (file in 0 until 8) {
            val isLight = (file + rank) % 2 == 1
            val m = (if (isLight) light else dark)[rnd.nextInt(4)]
            val cx = (m.lo[0] + m.hi[0]) / 2; val cz = (m.lo[2] + m.hi[2]) / 2
            val yaw = rnd.nextInt(4) * (PI.toFloat() / 2)
            val c = cos(yaw); val s = sin(yaw)
            // rotate the tile about its own centre
            val ox = -(c * cx + s * cz); val oz = -(-s * cx + c * cz)
            tm.add(m, file - 3.5f + ox, (rnd.nextFloat() - 0.5f) * 0.004f, 3.5f - rank + oz, yaw)
        }
        tiles = tm.build()

        val frame = data.mesh("frame")
        frameHalf = frame.hi[0]
        val pm = MeshMerger("props")
        pm.add(frame, 0f, 0f, 0f)
        val brazier = data.mesh("brazier")
        var oi = 0
        for (sx in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) {
            val x = 5.55f * sx; val z = 5.55f * sz
            pm.add(brazier, x, Ground.FLOOR, z, rnd.nextFloat() * 6.28f, 1.5f)
            braziers.add(floatArrayOf(x, Ground.FLOOR + 0.86f * 1.5f, z))
            occluders[oi++] = x; occluders[oi++] = z; occluders[oi++] = 0.3f; occluders[oi++] = 0.55f
        }
        val pillars = listOf(data.mesh("pillar0"), data.mesh("pillar1"))
        for (k in 0 until 8) {
            val a = (k + 0.5f) / 8f * 2f * PI.toFloat() + (rnd.nextFloat() - 0.5f) * 0.15f
            val r = 8.8f + rnd.nextFloat() * 0.8f
            val x = cos(a) * r; val z = sin(a) * r
            pm.add(pillars[k % 2], x, Ground.FLOOR, z, rnd.nextFloat() * 6.28f, 1f)
            if (k < 8 && oi < occluders.size) {
                occluders[oi++] = x; occluders[oi++] = z; occluders[oi++] = 0.62f; occluders[oi++] = 0.5f
            }
            // fallen rubble at the column's foot
            repeat(3) {
                val ra = rnd.nextFloat() * 6.28f
                val rr = 0.8f + rnd.nextFloat() * 0.9f
                val rock = data.mesh(if (rnd.nextBoolean()) "rock0" else "rock1")
                pm.add(rock, x + cos(ra) * rr, Ground.FLOOR - 0.02f, z + sin(ra) * rr, rnd.nextFloat() * 6.28f, 0.8f + rnd.nextFloat() * 1.6f)
            }
        }
        // a few stones strewn across the floor
        repeat(14) {
            val a = rnd.nextFloat() * 6.28f
            val r = 5.4f + rnd.nextFloat() * 3.2f
            val rock = data.mesh(if (rnd.nextBoolean()) "rock0" else "rock1")
            pm.add(rock, cos(a) * r, Ground.FLOOR - 0.02f, sin(a) * r, rnd.nextFloat() * 6.28f, 0.5f + rnd.nextFloat())
        }
        props = pm.build()
        pieces = GpuModel(listOf(tiles, props, data.mesh("pebble"), data.mesh("rock0"), data.mesh("rock1")))
        pebbleIndex = 2
    }
}
