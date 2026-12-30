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
}

// ./gradlew :dwe-sim:sim --args="--seeds 1-50 --workflows 100 --servers 2 --shards 3"
tasks.register<JavaExec>("sim") {
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("dev.dwe.sim.Main")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    standardInput = System.`in`
}
