package baker

import java.io.File
import kotlin.system.measureTimeMillis

val ASSETS = File("../../app/src/main/assets/models")
val OUT = File("out")

class StatueSpec(
    val name: String,
    val sculpt: () -> Sculpt,
    val h: Double,
    val lod0: Int,
    val lod1: Int,
    val frags: Int,
    val headY: Double,
    val top: Double,
)

val STATUES = listOf(
    StatueSpec("pawn", ::sculptPawn, 0.0042, 9000, 2600, 22, 0.9, 1.05),
    StatueSpec("rook", ::sculptRook, 0.0045, 9000, 2600, 26, 0.8, 1.1),
    StatueSpec("knight", ::sculptKnight, 0.0042, 14000, 4000, 30, 0.95, 1.25),
    StatueSpec("bishop", ::sculptBishop, 0.0042, 10000, 3000, 26, 1.03, 1.4),
    StatueSpec("queen", ::sculptQueen, 0.0042, 11000, 3200, 28, 1.12, 1.4),
    StatueSpec("king", ::sculptKing, 0.0045, 12000, 3500, 32, 1.24, 1.45),
)

fun main(args: Array<String>) {
    val fast = "--fast" in args
    val names = args.filter { !it.startsWith("--") }.ifEmpty { listOf("all") }
    val todo = if ("all" in names) STATUES.map { it.name } + listOf("board") else names
    for (n in todo) {
        val spec = STATUES.firstOrNull { it.name == n }
        val t = measureTimeMillis {
            when {
                spec != null -> bakeStatue(spec, fast)
                n == "board" -> bakeBoard(fast)
                else -> println("unknown target $n")
            }
        }
        println("== $n done in ${t / 1000.0}s")
    }
}

fun bakeStatue(spec: StatueSpec, fast: Boolean) {
    val sc = spec.sculpt()
    sc.updateBounds()
    println("${spec.name}: ${sc.parts.size} parts, ${sc.carves.size} carves, bounds ${sc.base.lo} .. ${sc.base.hi}")
    if (!fast) sc.makeChips()
    val h = if (fast) spec.h * 1.8 else spec.h
    var raw: TriMesh
    val tm = measureTimeMillis { raw = SurfaceNets.mesh(sc.field, sc.base.lo, sc.base.hi, h) }
    println("  surface nets: ${raw.nv} verts ${raw.nt} tris in ${tm}ms")
    var m0: TriMesh
    val td = measureTimeMillis { m0 = decimate(raw, spec.lod0) }
    println("  lod0: ${m0.nt} tris in ${td}ms")
    val m1 = decimate(m0, spec.lod1)
    println("  lod1: ${m1.nt} tris")
    var b0: Baked
    val tb = measureTimeMillis { b0 = bakeStatueMesh(sc, m0, "lod0", if (fast) 6 else 20) }
    println("  baked lod0 in ${tb}ms")
    preview(File(OUT, "${spec.name}.png"), b0, spec)
    previewBones(File(OUT, "${spec.name}_bones.png"), b0)
    if (fast) return
    val b1 = bakeStatueMesh(sc, m1, "lod1", 12)
    val (frags, seeds) = fracture(sc, spec.frags, 0.0075, 240)
    previewFrags(File(OUT, "${spec.name}_frags.png"), frags)
    val mf = ModelFile()
    mf.bones.addAll(sc.rig.bones)
    mf.meshes.add(b0); mf.meshes.add(b1)
    for (f in frags) { mf.frags.add(mf.meshes.size to f); mf.meshes.add(f.mesh) }
    mf.seeds.addAll(seeds)
    val file = File(ASSETS, "${spec.name}.mcm")
    mf.write(file)
    println("  wrote ${file.path} (${file.length() / 1024} KB)")
}

private val VIEWS = listOf(Preview.View(0.0), Preview.View(35.0), Preview.View(90.0), Preview.View(180.0))

fun shadeOf(b: Baked): FloatArray {
    val s = FloatArray(b.nv * 3)
    for (i in 0 until b.nv) {
        val cav = b.cav[i]
        s[i * 3] = b.ao[i] * (1f - 0.45f * maxOf(0f, cav)) + 0.15f * maxOf(0f, -cav)
        val m = b.mat[i]
        val (t0, t1) = when (m) {
            Mat.EMBER -> 2.5f to 1.0f
            Mat.GILD -> 0.9f to 0.6f
            Mat.IRON, Mat.ARMOR -> -0.6f to -0.2f
            Mat.MAIL -> -0.4f to -0.4f
            Mat.SKIN -> 0.3f to 0.1f
            Mat.WOOD, Mat.LEATHER -> 0.5f to 0.0f
            Mat.CLOTH -> -0.1f to 0.2f
            else -> 0f to 0f
        }
        s[i * 3 + 1] = t0; s[i * 3 + 2] = t1
        if (b.fresh[i] > 0.5f) { s[i * 3] = 1.15f; s[i * 3 + 1] = 0.6f; s[i * 3 + 2] = 0.4f }
    }
    return s
}

fun preview(file: File, b: Baked, spec: StatueSpec) {
    val top = spec.top
    Preview.render(file, b.pos, b.nrm, shadeOf(b), b.tris, VIEWS, 640, V3(0.0, top / 2, 0.0), top * 0.55)
    Preview.render(File(file.parentFile, file.nameWithoutExtension + "_close.png"), b.pos, b.nrm, shadeOf(b), b.tris,
        listOf(Preview.View(0.0, 5.0), Preview.View(40.0, 5.0), Preview.View(150.0, 5.0)), 640, V3(0.0, spec.headY - 0.08, 0.0), 0.2)
}

fun previewBones(file: File, b: Baked) {
    val s = FloatArray(b.nv * 3)
    for (i in 0 until b.nv) {
        val bone = b.b0[i]
        s[i * 3] = 0.7f + 0.3f * b.w0[i]
        s[i * 3 + 1] = ((bone * 37) % 11) / 5f - 1f
        s[i * 3 + 2] = ((bone * 53) % 7) / 3f - 1f
    }
    Preview.render(file, b.pos, b.nrm, s, b.tris, listOf(Preview.View(0.0), Preview.View(90.0)), 420)
}

fun previewFrags(file: File, frags: List<Fragment>) {
    val pos = ArrayList<Float>(); val nrm = ArrayList<Float>(); val sh = ArrayList<Float>(); val tris = ArrayList<Int>()
    var c0 = V3(0.0, 0.0, 0.0)
    for (f in frags) c0 = c0 + f.centroid
    c0 = c0 / frags.size.toDouble()
    for (f in frags) {
        val off = (f.centroid - c0) * 0.45
        val base = pos.size / 3
        val sb = shadeOf(f.mesh)
        for (i in 0 until f.mesh.nv) {
            pos.add((f.mesh.pos[i * 3] + off.x).toFloat()); pos.add((f.mesh.pos[i * 3 + 1] + off.y).toFloat()); pos.add((f.mesh.pos[i * 3 + 2] + off.z).toFloat())
            for (k in 0 until 3) { nrm.add(f.mesh.nrm[i * 3 + k]); sh.add(sb[i * 3 + k]) }
        }
        for (t in f.mesh.tris) tris.add(base + t)
    }
    Preview.render(file, pos.toFloatArray(), nrm.toFloatArray(), sh.toFloatArray(), tris.toIntArray(), listOf(Preview.View(20.0), Preview.View(200.0)), 520)
}

fun bakeBoard(fast: Boolean) = bakeBoardFile(fast)
