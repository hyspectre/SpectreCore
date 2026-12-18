dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.10-R0.1-SNAPSHOT")
    compileOnly("com.sk89q.worldguard:worldguard-bukkit:7.0.15")
    implementation(project(":api"))
    implementation(project(":content-runtime"))
    implementation(project(":event-runtime"))
    implementation(project(":core-runtime"))
    implementation(project(":storage-sqlite"))
    implementation(project(":item-runtime"))
    implementation(project(":resource-runtime"))
    implementation(project(":progression-runtime"))
    implementation(project(":combat-runtime"))
    implementation(project(":production-runtime"))
    implementation(project(":equipment-runtime"))
    implementation(project(":social-runtime"))
    implementation(project(":adventure-runtime"))
    implementation(project(":dungeon-runtime"))
    implementation(project(":activity-runtime"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}

tasks.processResources {
    filesMatching("plugin.yml") {
        expand("version" to project.version)
    }
}

tasks.jar {
    // The runtime configuration carries the project-jar build dependencies.
    dependsOn(configurations.runtimeClasspath)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from({
        configurations.runtimeClasspath.get()
            .filter { it.isFile && it.name.endsWith(".jar") }
            .map { zipTree(it) }
    })
    manifest {
        attributes["Implementation-Title"] = "SpectreCore"
        attributes["Implementation-Version"] = project.version
    }
}
