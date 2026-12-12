// Desktop preview: renders the game's 3D Scene with Mesa/LWJGL and saves PNG frames to out/.
// Run from the repo root:  EGL_PLATFORM=surfaceless ./gradlew -p tools/scene-preview run
plugins {
    kotlin("jvm") version "2.1.21"
    application
}
repositories { mavenCentral() }
val lwjgl = "3.3.4"
dependencies {
    implementation("org.lwjgl:lwjgl:$lwjgl")
    implementation("org.lwjgl:lwjgl-egl:$lwjgl")
    implementation("org.lwjgl:lwjgl-opengles:$lwjgl")
    runtimeOnly("org.lwjgl:lwjgl:$lwjgl:natives-linux")
    runtimeOnly("org.lwjgl:lwjgl-opengles:$lwjgl:natives-linux")
}
kotlin { jvmToolchain(21) }
sourceSets {
    main {
        kotlin.srcDir("../../app/src/main/java/com/magicchess/engine")
        kotlin.srcDir("../../app/src/main/java/com/magicchess/arena")
        kotlin.exclude("**/ArenaView.kt")
    }
}
application { mainClass.set("HarnessKt") }
