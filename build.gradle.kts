import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.ComposeExtension
import org.jetbrains.compose.desktop.DesktopExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.gradle.api.tasks.Sync
import org.gradle.language.jvm.tasks.ProcessResources
import org.gradle.api.tasks.testing.Test

buildscript {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.3.21")
        classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.3.21")
        classpath("org.jetbrains.compose:compose-gradle-plugin:1.10.3")
    }
}

val appVersion = "0.1.0"

apply(plugin = "org.jetbrains.kotlin.jvm")
apply(plugin = "org.jetbrains.kotlin.plugin.compose")
apply(plugin = "org.jetbrains.compose")

group = "dotahelper"
version = appVersion

extensions.configure<KotlinJvmProjectExtension> {
    jvmToolchain(17)
}

dependencies {
    "implementation"("org.jetbrains.compose.desktop:desktop-jvm-windows-x64:1.10.3")
    "implementation"("org.jetbrains.compose.foundation:foundation-desktop:1.10.3")
    "implementation"("org.jetbrains.compose.material:material-desktop:1.10.3")
    "implementation"("com.google.code.gson:gson:2.11.0")

    "testImplementation"("org.jetbrains.kotlin:kotlin-test-junit:2.3.21")
    "testImplementation"("junit:junit:4.13.2")
}

tasks.named<ProcessResources>("processResources") {
    from("data") {
        include("import_matchups.json", "dotabuff_matchups.json", "opendota_matchups.json")
        into("data")
    }
}

val asciiTestClassesRoot = File(System.getProperty("java.io.tmpdir"), "dota2helper-gradle-test-classes")
val syncTestClassesToAsciiPath by tasks.registering(Sync::class) {
    dependsOn("testClasses")
    into(asciiTestClassesRoot)
    from(layout.buildDirectory.dir("classes/java/test")) { into("test") }
    from(layout.buildDirectory.dir("classes/kotlin/test")) { into("test") }
    from(layout.buildDirectory.dir("classes/java/main")) { into("main") }
    from(layout.buildDirectory.dir("classes/kotlin/main")) { into("main") }
    from(layout.buildDirectory.dir("resources/main")) { into("resources/main") }
    from(layout.buildDirectory.dir("resources/test")) { into("resources/test") }
}

tasks.withType<Test>().configureEach {
    useJUnit()
    dependsOn(syncTestClassesToAsciiPath)
    testClassesDirs = files(File(asciiTestClassesRoot, "test"))
    classpath = files(
        File(asciiTestClassesRoot, "test"),
        File(asciiTestClassesRoot, "main"),
        File(asciiTestClassesRoot, "resources/main"),
        File(asciiTestClassesRoot, "resources/test"),
        configurations.getByName("testRuntimeClasspath"),
    )
}

extensions.configure<ComposeExtension>("compose") {
    extensions.configure<DesktopExtension>("desktop") {
        application {
            mainClass = "dotahelper.MainKt"

            nativeDistributions {
                targetFormats(TargetFormat.Exe, TargetFormat.Msi)
                packageName = "Dota2Helper"
                packageVersion = appVersion
                description = "Dota 2 counter-pick helper"
                vendor = "Ivan Chugreev"
            }
        }
    }
}
