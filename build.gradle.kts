// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.4.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20"
    id("org.jetbrains.compose") version "1.12.2"
}

group = "yuphy"
version = Regex("\"version\": *\"([^\"]+)\"").find(file("package.json").readText())!!.groupValues[1]

repositories {
    mavenCentral()
    google()
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("com.google.code.gson:gson:2.13.1")
    implementation("net.java.dev.jna:jna:5.14.0")
    implementation("org.apache.pdfbox:pdfbox:2.0.37")
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_21
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 21
    options.encoding = "UTF-8"
}

// The standalone Windows launcher only carries the application directory.
tasks.processResources {
    from(listOf("LICENSE", "NOTICE.md", "THIRD-PARTY.md")) { into("META-INF/yuphy") }
}

compose.desktop {
    application {
        mainClass = "yuphy.desktop.MainKt"
        jvmArgs("-Dfile.encoding=UTF-8", "-Xmx1g", "-Dyuphy.version=$version")
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "yuphy"
            packageVersion = version.toString()
            description = "yuphy IDE: a coding agent for any OpenAI-compatible model"
            vendor = "Abibulla Akimov"
            // the agent needs HTTP, TLS, git output in any encoding and MCP servers: all of the runtime is simpler and safer
            includeAllModules = true
            macOS {
                bundleID = "yuphy.ide"
                dockName = "yuphy IDE"
                iconFile.set(project.file("icons/icon.icns"))
            }
            windows {
                iconFile.set(project.file("icons/icon.ico"))
                menu = true
                shortcut = true
                perUserInstall = true
                upgradeUuid = "8d0b7c5e-6a4f-4f3b-9a53-3d2f1c7e9b10"
            }
            linux {
                iconFile.set(project.file("icons/icon.png"))
                shortcut = true
            }
        }
    }
}

// On Windows the plugin asks for the folder of WiX even when no installer is made and WiX is not used:
// any folder is fine then. When WiX is downloaded, the plugin puts its own folder here.
tasks.withType<AbstractJPackageTask>().configureEach {
    wixToolsetDir.convention(layout.projectDirectory.dir("icons"))
    if (name == "createDistributable" && System.getProperty("os.name") == "Linux") {
        val launcher = layout.projectDirectory.file("launchers/launch-linux.sh").asFile
        val app = layout.buildDirectory.dir("compose/binaries/main/app/yuphy")
        inputs.file(launcher)
        doLast {
            val executable = app.get().file("bin/yuphy").asFile
            val native = app.get().file("lib/yuphy").asFile
            check(executable.renameTo(native))
            launcher.copyTo(executable)
            check(executable.setExecutable(true, false))
        }
    }
}

// Tests of the engine, of the program without a window and of the rules of docs/ARCHITECTURE.md: ./gradlew selfTest
fun selfTest(name: String, entry: String) = tasks.register<JavaExec>(name) {
    group = "verification"
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = entry
    jvmArgs("-ea", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8")
    // the tests see the same git on every computer
    environment("GIT_CONFIG_GLOBAL", file("src/test/resources/git.config").absolutePath)
    environment("GIT_CONFIG_NOSYSTEM", "1")
}

val engineTest = selfTest("engineTest", "yuphy.engine.EngineTests")
val desktopTest = selfTest("desktopTest", "yuphy.desktop.DesktopTestsKt")
tasks.register("selfTest") {
    group = "verification"
    description = "Runs all the tests against a fake provider"
    dependsOn(engineTest, desktopTest)
}

// "build" and "check" run them too. There is no test framework, so the usual task has nothing to do.
tasks.named("test") { enabled = false }
tasks.named("check") { dependsOn("selfTest") }
