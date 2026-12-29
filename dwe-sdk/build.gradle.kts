// Worker, deterministic executor, Workflow/Activity APIs. Phase 1+.
// Talks to the server only over the wire contract in dwe-common; must never depend on dwe-server.
dependencies {
    api(project(":dwe-common"))
}
