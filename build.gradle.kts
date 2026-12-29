plugins {
    // Applied only in dwe-server. Declared here so the version lives in one place.
    id("org.springframework.boot") version "3.5.16" apply false
}

// Keep in step with the plugin version above. Used only as a BOM so that Jackson,
// Flyway, Testcontainers and JUnit versions agree across every module.
val springBootVersion = "3.5.16"

subprojects {
    apply(plugin = "java-library")

    repositories {
        mavenCentral()
    }

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
    }

    dependencies {
        "implementation"(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
        "testImplementation"("org.junit.jupiter:junit-jupiter")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        testLogging {
            events("failed", "skipped")
            showStandardStreams = false
        }
    }
}
