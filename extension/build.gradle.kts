plugins { java }

val androidSdk = providers.environmentVariable("ANDROID_HOME")
    .orElse("${System.getProperty("user.home")}/Android/Sdk")
val androidJar = androidSdk.map { "$it/platforms/android-36/android.jar" }
val d8 = configurations.create("d8")
// Compile-time stand-ins for Gboard classes the extension extends; never packaged.
val stubs = sourceSets.create("stubs")

dependencies {
    d8("com.android.tools:r8:9.5.28")
    compileOnly(files(androidJar))
    compileOnly(stubs.output)
    "stubsCompileOnly"(files(androidJar))
}
java { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }

tasks.register<JavaExec>("dex") {
    dependsOn(tasks.jar)
    val output = layout.buildDirectory.dir("dex")
    inputs.file(tasks.jar.flatMap { it.archiveFile })
    outputs.dir(output)
    doFirst { output.get().asFile.mkdirs() }
    classpath = d8
    mainClass = "com.android.tools.r8.D8"
    args(
        "--release", "--min-api", "28",
        "--lib", androidJar.get(),
        "--output", output.get().asFile, tasks.jar.get().archiveFile.get().asFile,
    )
}

val testReleases = tasks.register<JavaExec>("testReleases") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "local.gboardhex.updater.ReleaseTest"
    enableAssertions = true
}
tasks.check { dependsOn(testReleases) }
