// Offline sculpting tool: builds the statues, board and props from signed distance fields,
// meshes and decimates them, bakes occlusion/material/skin weights, pre-fractures the statues
// and writes the binary model files the game loads from app/src/main/assets/models.
// Run from the repo root:  ./gradlew -p tools/statue-baker run --args="all"
plugins {
    kotlin("jvm") version "2.1.21"
    application
}
repositories { mavenCentral() }
kotlin { jvmToolchain(21) }
application {
    mainClass.set("baker.MainKt")
    applicationDefaultJvmArgs = listOf("-Xmx11g", "-Xss16m")
}
tasks.named<JavaExec>("run") { workingDir = rootProject.projectDir }
