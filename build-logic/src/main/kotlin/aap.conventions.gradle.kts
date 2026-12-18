import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    id("org.jetbrains.kotlin.jvm")
}

group = "no.nav.aap.oppgave"
version = providers.gradleProperty("version").getOrElse("0.0.0")

val kelvinLibs = the<VersionCatalogsExtension>().named("kelvinLibs")

@Suppress("UnstableApiUsage")
testing {
    suites.named<JvmTestSuite>("test") {
        useJUnitJupiter(kelvinLibs.findVersion("junit-jupiter").orElseThrow().requiredVersion)
    }
}

tasks.withType<Test>().configureEach {
    maxParallelForks = Runtime.getRuntime().availableProcessors()
    testLogging {
        events("passed", "skipped", "failed")
    }
}

val moduleId = "${rootProject.name}-${project.name}"
tasks.named<Jar>("jar") {
    archiveBaseName.set(moduleId)
}

kotlin {
    jvmToolchain(25)
    compilerOptions {
        apiVersion.set(KotlinVersion.KOTLIN_2_3)
        languageVersion.set(KotlinVersion.KOTLIN_2_3)
        // Unngå kollisjoner mellom .kotlin_module-filer på tvers av repoer i fat JAR-en.
        moduleName.set(moduleId)
    }
}

val toolchainLauncher = javaToolchains.launcherFor(java.toolchain)
tasks.withType<JavaExec>().configureEach {
    javaLauncher.set(toolchainLauncher)
}
