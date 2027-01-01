// Demo workflows (order fulfilment). Phase 1+. Uses the SDK only, never server internals.
// The end-to-end tests do not link the server: they launch its bootJar and the worker as real
// operating-system processes, so a worker can be killed with SIGKILL and the module boundary holds.
dependencies {
    implementation(project(":dwe-sdk"))

    // The chaos test reads the container's database with the sim's checkers (S4.2). Test scope only: dwe-examples main still sees the SDK alone.
    testImplementation(project(":dwe-sim"))
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testRuntimeOnly("org.postgresql:postgresql")
}

tasks.test {
    dependsOn(":dwe-server:bootJar")
    val serverLibs = project(":dwe-server").layout.buildDirectory.dir("libs")
    val workerClasspath = sourceSets["main"].runtimeClasspath
    doFirst {
        systemProperty("dwe.server.libs", serverLibs.get().asFile.path)
        systemProperty("dwe.worker.classpath", workerClasspath.asPath)
        System.getProperty("dwe.test.shard-count")?.let { systemProperty("dwe.test.shard-count", it) }
        System.getProperty("dwe.test.servers")?.let { systemProperty("dwe.test.servers", it) }
    }
    testLogging {
        showStandardStreams = false
    }
}

// demo/crash-recovery.sh runs the worker as a plain process: copy its runtime classpath (the SDK, common and their
// dependencies, plus the examples jar) to one directory so the script can start it with `java -cp 'build/demo/lib/*'`.
tasks.register<Sync>("demoDist") {
    from(tasks.jar)
    from(sourceSets["main"].runtimeClasspath.filter { it.isFile })
    into(layout.buildDirectory.dir("demo/lib"))
}
