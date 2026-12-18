pluginManagement {
    includeBuild("build-logic")
}

rootProject.name = "oppgave"

include(
    "app",
    "dbflyway",
    "api-kontrakt"
)

dependencyResolutionManagement {
    versionCatalogs {
        create("kelvinLibs") {
            from("no.nav.aap.kelvin:version-catalog:3.0.8")
        }
    }
    @Suppress("UnstableApiUsage")
    repositories {
        maven("https://github-package-registry-mirror.gc.nav.no/cached/maven-release") {
            content { includeGroupByRegex("no\\.nav\\..*") }
        }
        mavenCentral()
        mavenLocal()
    }
}
