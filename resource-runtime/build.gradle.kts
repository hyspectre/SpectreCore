dependencies {
    api(project(":api"))
    implementation(project(":core-runtime"))
    implementation(project(":content-runtime"))
    implementation("org.yaml:snakeyaml:2.4")
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}
