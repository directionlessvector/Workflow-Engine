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
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** HTTP/JSON over the wire contract in dwe-common. Polls are long polls: 204 means "nothing yet". */
@RestController
@RequestMapping("/api")
class WorkflowController {

    private final WorkflowService service;

    WorkflowController(WorkflowService service) {
        this.service = service;
    }

    @PostMapping("/workflows")
    StartWorkflowResponse start(@RequestBody StartWorkflowRequest request) {
        return service.start(request);
    }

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
    void completeWorkflowTask(@RequestBody RespondWorkflowTaskCompletedRequest request) {
        service.completeWorkflowTask(request);
    }

    @PostMapping("/activity-tasks/poll")
    ResponseEntity<PollActivityTaskResponse> pollActivityTask(@RequestBody PollTaskRequest request)
            throws InterruptedException {
        return service.pollActivityTask(request).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/activity-tasks/complete")
    void completeActivityTask(@RequestBody RespondActivityTaskCompletedRequest request) {
        service.completeActivityTask(request);
    }

    @PostMapping("/workflow-tasks/fail")
    void failWorkflowTask(@RequestBody RespondWorkflowTaskFailedRequest request) {
        service.failWorkflowTask(request);
    }

    @PostMapping("/activity-tasks/fail")
    void failActivityTask(@RequestBody RespondActivityTaskFailedRequest request) {
        service.failActivityTask(request);
    }
}
