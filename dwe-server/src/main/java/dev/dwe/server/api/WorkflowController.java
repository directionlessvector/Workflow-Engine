package dev.dwe.server.api;

import dev.dwe.common.api.GetHistoryResponse;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondActivityTaskFailedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.RespondWorkflowTaskFailedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.api.StartWorkflowResponse;
import dev.dwe.server.service.WorkflowService;
import dev.dwe.server.shard.ShardManager;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** HTTP/JSON over the wire contract in dwe-common. Polls are long polls: 204 means "nothing yet". */
@RestController
@RequestMapping("/api")
class WorkflowController {

    private final WorkflowService service;
    private final ShardForwarder forwarder;
    private final ShardManager shards;

    WorkflowController(WorkflowService service, ShardForwarder forwarder, ShardManager shards) {
        this.service = service;
        this.forwarder = forwarder;
        this.shards = shards;
    }

    /** A write is served here if this server owns its shard, otherwise sent to the owner (ADR-024). */
    private ResponseEntity<?> routed(int shardId, String path, Object request, String forwarded, Supplier<Object> local) {
        Optional<ResponseEntity<byte[]>> remote = forwarder.unlessOwner(shardId, path, request, forwarded);
        if (remote.isPresent()) {
            return remote.get();
        }
        Object result = local.get();
        return result == null ? ResponseEntity.ok().build() : ResponseEntity.ok(result);
    }

    @PostMapping("/workflows")
    ResponseEntity<?> start(@RequestBody StartWorkflowRequest request,
            @RequestHeader(name = ShardForwarder.FORWARDED, required = false) String forwarded) {
        return routed(shards.shardIdOf(request.workflowId()), "/api/workflows", request, forwarded,
                () -> service.start(request));
    }

    /** Any server can read a history: it is in the database, and reading it takes no lease. */
    @GetMapping("/workflows/{workflowId}/runs/{runId}/history")
    GetHistoryResponse history(@PathVariable String workflowId, @PathVariable UUID runId) {
        return service.getHistory(workflowId, runId);
    }

    @PostMapping("/workflow-tasks/poll")
    ResponseEntity<PollWorkflowTaskResponse> pollWorkflowTask(@RequestBody PollTaskRequest request)
            throws InterruptedException {
        return service.pollWorkflowTask(request).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/workflow-tasks/complete")
    ResponseEntity<?> completeWorkflowTask(@RequestBody RespondWorkflowTaskCompletedRequest request,
            @RequestHeader(name = ShardForwarder.FORWARDED, required = false) String forwarded) {
        return routed(request.taskToken().shardId(), "/api/workflow-tasks/complete", request, forwarded, () -> {
            service.completeWorkflowTask(request);
            return null;
        });
    }

    @PostMapping("/activity-tasks/poll")
    ResponseEntity<PollActivityTaskResponse> pollActivityTask(@RequestBody PollTaskRequest request)
            throws InterruptedException {
        return service.pollActivityTask(request).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/activity-tasks/complete")
    ResponseEntity<?> completeActivityTask(@RequestBody RespondActivityTaskCompletedRequest request,
            @RequestHeader(name = ShardForwarder.FORWARDED, required = false) String forwarded) {
        return routed(request.taskToken().shardId(), "/api/activity-tasks/complete", request, forwarded, () -> {
            service.completeActivityTask(request);
            return null;
        });
    }

    @PostMapping("/workflow-tasks/fail")
    ResponseEntity<?> failWorkflowTask(@RequestBody RespondWorkflowTaskFailedRequest request,
            @RequestHeader(name = ShardForwarder.FORWARDED, required = false) String forwarded) {
        return routed(request.taskToken().shardId(), "/api/workflow-tasks/fail", request, forwarded, () -> {
            service.failWorkflowTask(request);
            return null;
        });
    }

    @PostMapping("/activity-tasks/fail")
    ResponseEntity<?> failActivityTask(@RequestBody RespondActivityTaskFailedRequest request,
            @RequestHeader(name = ShardForwarder.FORWARDED, required = false) String forwarded) {
        return routed(request.taskToken().shardId(), "/api/activity-tasks/fail", request, forwarded, () -> {
            service.failActivityTask(request);
            return null;
        });
    }
}
