/*
 * Copyright (c) KleinerHacker alias Pfeiffer C Soft 2026.
 * This work is licensed under the Apache License, Version 2.0.
 * You may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, this software is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and limitations.
 */

plugins {
    application
    id("org.javamodularity.moduleplugin") version "2.1.0"
    id("org.openjfx.javafxplugin") version "0.1.0"
    id("org.beryx.jlink") version "4.1.1"
}

application {
    mainModule.set("org.pcsoft.app.aighost.ui")
    mainClass.set("org.pcsoft.app.aighost.app.LauncherKt")
    applicationName = "ghost-ui"

    // JavaFX loads its native graphics library through System::load. Since JDK 24 that is a restricted
    // call and the JVM warns about it unless the calling module is granted native access up front.
    applicationDefaultJvmArgs = listOf("--enable-native-access=javafx.graphics")
}

javafx {
    version = "25.0.1"
    modules = listOf("javafx.controls", "javafx.fxml")
}

// Pinned once in the root build; the coordinate itself is documented there.
val simplayVersion: String by rootProject.extra

val testFxVersion = "4.0.18"
val log4jVersion = "2.26.1"

dependencies {
    implementation(project(":lib:ai-ghost-model"))
    implementation(project(":lib:ai-ghost-fx-model"))
    implementation(project(":lib:ai-ghost-ai"))
    // Carries AiProviderExtensionConfig, the "ai" extension point pluggiat resolves a provider
    // plugin's manifest entries against.
    implementation(project(":lib:plugin:ai-ghost-plugin-system"))
    // PluginLoadStartupStep builds and runs pluggiat's own PluginManager directly, discovering and
    // isolating AI provider plugins while the splash screen is shown.
    implementation("org.pcsoft.framework:pluggiat:0.1.0")
    // AiProviderRegistry/ConfigModelReader (org.pcsoft.app.aighost.app.plugin) reflect on a
    // provider's configuration class - our own UI form model, independent of pluggiat.
    implementation(kotlin("reflect"))
    // The block builders that turn a book part, the title page and the copyright page into layout
    // input.
    implementation(project(":lib:ai-ghost-layouting-model"))
    // simPlay's JavaFX renderer: the font probe (IP-34) checks family availability and takes the
    // measurement fingerprint.
    implementation("org.pcsoft.framework:simplay-fx:$simplayVersion")
    // FontAvailability, the outcome enum FxFontProbe.checkAvailability answers with. simplay-fx's own
    // published metadata only carries this on its runtime variant, not its compile (api) variant, so
    // it has to be named here explicitly to compile against it.
    implementation("org.pcsoft.framework:simplay-common:$simplayVersion")

    implementation("io.arrow-kt:arrow-core:2.3.0.1")
    implementation("org.apache.commons:commons-lang3:3.20.0")

    implementation("org.controlsfx:controlsfx:11.2.5")
    implementation("de.saxsys:mvvmfx:1.8.0")

    // The startup area finds its steps by scanning the package they live in, instead of a hand kept list.
    implementation("io.github.classgraph:classgraph:4.8.196")

    // The application logs against the SLF4J API only; Log4j 2 is the implementation behind it and
    // is bound through the SLF4J provider, so no code ever touches a Log4j type.
    implementation("org.slf4j:slf4j-api:2.0.19")
    runtimeOnly("org.apache.logging.log4j:log4j-core:${log4jVersion}")
    runtimeOnly("org.apache.logging.log4j:log4j-slf4j2-impl:${log4jVersion}")

    testImplementation("org.testfx:testfx-core:${testFxVersion}")
    // TestFX still pulls the JUnit artifacts of its own generation, which collide with the platform used here.
    testImplementation("org.testfx:testfx-junit5:${testFxVersion}") {
        exclude(group = "org.junit.jupiter")
        exclude(group = "org.junit.platform")
    }
    // Monocle provides the headless glass platform TestFX runs on, so no window is opened.
    testImplementation("org.testfx:openjfx-monocle:21.0.2")
}

tasks.withType<Test> {
    // The UI tests must not open a window.
    systemProperty("testfx.robot", "glass")
    systemProperty("testfx.headless", "true")
    systemProperty("glass.platform", "Monocle")
    systemProperty("monocle.platform", "Headless")
    systemProperty("prism.order", "sw")
    systemProperty("java.awt.headless", "true")
}

// The module plugin only ever puts its own "test" task on the module path in the first place, so
// only that task carries the TestModuleOptions extension; a Test task registered by hand, like
// integrationTest below, already runs on the classpath and needs no override here.
tasks.named<Test>("test") {
    // Monocle reaches into internals of javafx.graphics, which the module path does not allow, and
    // ResourceBundle.Control is unsupported inside a named module - so the tests run on the classpath.
    extensions.getByType(org.javamodularity.moduleplugin.extensions.TestModuleOptions::class.java)
        .runOnClasspath = true

    // Integration tests ("...IT") cover a complete feature or aim at performance, per the `testing`
    // skill; they run apart from the plain developer tests so they can be re-run on their own, but
    // `check` - and with it `build` - always exercises them as well.
    filter { excludeTestsMatching("*IT") }
}

val integrationTest = tasks.register<Test>("integrationTest") {
    group = "verification"
    description = "Runs the integration tests (\"...IT\") of app/ui"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("*IT") }
}

tasks.named("check") {
    dependsOn(integrationTest)
}

// The dialogs are looked at by a human being, not by an assertion: their icons have to keep their
// contrast in both colour schemes and their layout has to survive an unfolded details pane. The demo
// that opens them lives in its own source set, so it is neither shipped with the application nor run
// by the tests, and it is compiled only when somebody starts it on purpose.
val demo: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets["main"].output
    runtimeClasspath += sourceSets["main"].output
}

configurations["demoImplementation"].extendsFrom(configurations["implementation"])
configurations["demoRuntimeOnly"].extendsFrom(configurations["runtimeOnly"])

tasks.register<JavaExec>("runDialogDemo") {
    group = "demo"
    description = "Opens every dialog of the application for a manual look. Hangs on no other task " +
            "and is never run by `build` or `test`."

    mainClass.set("org.pcsoft.app.aighost.app.ui.dialog.DialogDemoKt")
    classpath = demo.runtimeClasspath
    // The demo runs on the classpath, the way the UI tests do, so JavaFX is loaded as a plain library.
    jvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

// The Ghost Writer font is drawn by the vector generator in `tools/font`. The generated file is
// checked in and is what every build ships, so the generator is only run when somebody asks for it:
// the task hangs on no other task and has to be called on purpose after the generator was changed.
val fontGeneratorDir = rootProject.layout.projectDirectory.dir("tools/font")
val fontFile = layout.projectDirectory.file("src/main/resources/fonts/GhostWriter-Regular.ttf")

tasks.register("generateFont") {
    group = "font"
    description = "Regenerates the checked in Ghost Writer TrueType font from the vector generator " +
            "in tools/font. Needs Python with fontTools and is never run by another task."

    inputs.dir(fontGeneratorDir).withPropertyName("generator")
    outputs.file(fontFile).withPropertyName("font")

    val generatorDir = fontGeneratorDir.asFile
    val target = fontFile.asFile

    doLast {
        val interpreter = listOf("python", "python3").firstOrNull { candidate ->
            runCatching {
                ProcessBuilder(candidate, "-c", "import fontTools")
                    .redirectErrorStream(true)
                    .start()
                    .waitFor() == 0
            }.getOrDefault(false)
        }

        // The task is only started on purpose, so doing nothing would leave the caller with an
        // unchanged font and no idea why.
        checkNotNull(interpreter) {
            "Font generation needs Python with fontTools, see tools/font/requirements.txt"
        }

        val process = ProcessBuilder(interpreter, "build_font.py", target.absolutePath)
            .directory(generatorDir)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0) { "Font generation failed:\n$output" }
        logger.lifecycle(output.trim())
    }
}

jlink {
    // mvvmfx, arrow and typetools carry no module descriptor, so they are welded into one merged
    // module whose descriptor is generated and then compiled on its own. That compilation only sees
    // the two staging directories of the plugin, and neither JavaFX nor the Kotlin standard library
    // is staged there - the merged descriptor requires both and javac reports them as not found.
    // Naming them here copies their JARs into the staging directory, so the descriptor resolves.
    addExtraDependencies("javafx", "kotlin")

    imageZip.set(layout.buildDirectory.file("/distributions/ghost-ui-image-${javafx.platform.classifier}.zip"))
    options.set(listOf("--strip-debug", "--compress", "zip-6", "--no-header-files", "--no-man-pages"))
    launcher {
        name = "ghost-ui"
    }
}

// The shipped archive: the two start scripts at the root, every JAR below "libs". The layout the
// application plugin produces (bin/ + lib/, wrapped in a version folder) is not what we ship, so its
// archive tasks are disabled in favour of `packageDist`.
tasks.named("distZip") { enabled = false }
tasks.named("distTar") { enabled = false }

val packageDist = tasks.register<Zip>("packageDist") {
    group = "distribution"
    description = "Packs the application into a ZIP: start scripts at the root, all JARs in libs"

    archiveBaseName.set("ghost-ui")
    archiveVersion.set(project.version.toString())
    // JavaFX resolves to the classifier of the building host, so the archive names that host.
    archiveClassifier.set(javafx.platform.classifier)
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))

    // No version folder inside the archive - the scripts sit directly at the root.
    into("")

    from(layout.projectDirectory.dir("src/dist")) {
        filePermissions { unix("0755") }
    }

    into("libs") {
        from(tasks.named("jar"))
        from(configurations.named("runtimeClasspath"))
    }
}

tasks.named("assemble") {
    dependsOn(packageDist)
}
