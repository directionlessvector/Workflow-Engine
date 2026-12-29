// Wire contract: event and command types and their serialization.
// Depends on nothing but Jackson. Neither server nor SDK internals may leak in here.
dependencies {
    api("com.fasterxml.jackson.core:jackson-databind")
    api("com.fasterxml.jackson.datatype:jackson-datatype-jsr310")
}
