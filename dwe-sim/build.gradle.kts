// Deterministic simulation (ADR-028): a serialised driver over the real engine and a real Postgres.
// The one module allowed to see both dwe-server and dwe-sdk. Nothing depends on it.
dependencies {
    implementation(project(":dwe-common"))
    implementation(project(":dwe-server"))
    implementation(project(":dwe-sdk"))

    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.testcontainers:postgresql")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    // The fixture recorder (src/test) runs the example workflows. A test-scope project dependency, not an external one; nothing
    // in a production module depends on dwe-sim or gains a dependency from this line.
    testImplementation(project(":dwe-examples"))
}

// ./gradlew :dwe-sim:recordHistories  (by hand; never part of the test run) rewrites the committed replay fixtures
tasks.register<JavaExec>("recordHistories") {
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.dwe.sim.record.HistoryRecorder")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    args(project(":dwe-examples").layout.projectDirectory.dir("src/test/resources/histories").asFile.path)
}

// ./gradlew :dwe-sim:sim --args="--seeds 1-50 --workflows 100 --servers 2 --shards 3"
tasks.register<JavaExec>("sim") {
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("dev.dwe.sim.Main")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    standardInput = System.`in`
}
