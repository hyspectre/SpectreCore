dependencies {
    api(project(":api"))
    implementation("org.xerial:sqlite-jdbc:3.50.3.0")
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}
