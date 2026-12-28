// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import org.gradle.workers.WorkerExecutor
import javax.inject.Inject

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
object Checks {
    const val desktop = "yuphy.desktop.DesktopTestsKt"

    fun configure(spec: JavaExecSpec, entry: String, runtime: FileCollection, gitConfig: File) {
        spec.classpath = runtime
        spec.mainClass.set(entry)
        spec.jvmArgs("-ea", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8")
        spec.environment("GIT_CONFIG_GLOBAL", gitConfig.absolutePath)
        spec.environment("GIT_CONFIG_NOSYSTEM", "1")
    }
}

// Workers only schedule the processes. Each desktop suite owns its JVM, Swing queue and test state.
abstract class DesktopSuite @Inject constructor(private val exec: ExecOperations) :
    WorkAction<DesktopSuite.Parameters> {
    interface Parameters : WorkParameters {
        val runtime: ConfigurableFileCollection
        val config: RegularFileProperty
        val suite: Property<String>
    }

    override fun execute() {
        exec.javaexec {
            Checks.configure(this, Checks.desktop, parameters.runtime, parameters.config.get().asFile)
            args(parameters.suite.get())
        }.assertNormalExitValue()
    }
}

abstract class DesktopSuites @Inject constructor(private val workers: WorkerExecutor) : DefaultTask() {
    @get:Classpath abstract val runtime: ConfigurableFileCollection
    @get:InputFile abstract val config: RegularFileProperty

    @TaskAction
    fun runSuites() {
        val queue = workers.noIsolation()
        for (name in listOf("integration", "workspace")) {
            queue.submit(DesktopSuite::class.java) {
                runtime.from(this@DesktopSuites.runtime)
                config.set(this@DesktopSuites.config)
                suite.set(name)
            }
        }
        queue.await()
    }
}

val testRuntime = sourceSets.test.get().runtimeClasspath
val gitConfig = layout.projectDirectory.file("src/test/resources/git.config")

fun selfTest(name: String, entry: String) = tasks.register<JavaExec>(name) {
    group = "verification"
    Checks.configure(this, entry, testRuntime, gitConfig.asFile)
}

val engineTest = selfTest("engineTest", "yuphy.engine.EngineTests")
val desktopTest =
    if (providers.gradleProperty("parallelDesktop").orNull.toBoolean()) {
        tasks.register<DesktopSuites>("desktopTest") {
            group = "verification"
            runtime.from(testRuntime)
            config.set(gitConfig)
        }
    } else selfTest("desktopTest", Checks.desktop)

tasks.register("selfTest") {
    group = "verification"
    description = "Runs all the tests against a fake provider"
    dependsOn(engineTest, desktopTest)
}

// "build" and "check" run them too. There is no test framework, so the usual task has nothing to do.
tasks.named("test") { enabled = false }
tasks.named("check") { dependsOn("selfTest") }
