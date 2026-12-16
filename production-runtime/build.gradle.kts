dependencies {
    api(project(":api"))
    testImplementation(project(":item-runtime"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}
