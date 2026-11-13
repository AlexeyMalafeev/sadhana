plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    testLogging { events("failed"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

// Renders a few minutes of each music preset to WAV files so they can be auditioned on a computer.
tasks.register<JavaExec>("renderDemos") {
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("sadhana.core.audio.RenderDemosKt")
    args = listOf(layout.buildDirectory.dir("demos").get().asFile.absolutePath)
}

// Prints a handful of generated practices for eyeballing.
tasks.register<JavaExec>("samples") {
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("sadhana.core.SamplesKt")
}

// Prints the flute's melody with memory in a few ragas, in sargam, for eyeballing.
tasks.register<JavaExec>("alapSamples") {
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("sadhana.core.audio.AlapSamplesKt")
}

// Writes the pose list (id, names, style) as JSON, for the image tooling.
tasks.register<JavaExec>("exportPoses") {
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("sadhana.core.ExportPosesKt")
    args = listOf(layout.buildDirectory.file("poses.json").get().asFile.absolutePath)
}

// Measures each music preset's loudness over several seeds and suggests level trims.
tasks.register<JavaExec>("measureLoudness") {
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("sadhana.core.audio.MeasureLoudnessKt")
}

// Prints a checksum of each preset's output for a fixed seed, to see whether a change alters saved pieces.
tasks.register<JavaExec>("fingerprint") {
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("sadhana.core.audio.FingerprintKt")
}
