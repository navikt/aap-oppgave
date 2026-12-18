plugins {
    base
    // Del Kotlin-pluginens classpath med modulene, også appen som laster Ktor-pluginen.
    id("aap.conventions") apply false
}

tasks.register("test") {
    group = "verification"
    description = "Runs the tests in all subprojects."
    dependsOn(subprojects.map { "${it.path}:test" })
}

for (taskName in listOf("clean", "build", "assemble", "check")) {
    tasks.named(taskName) {
        dependsOn(subprojects.map { it.path + ":$taskName" })
    }
}
