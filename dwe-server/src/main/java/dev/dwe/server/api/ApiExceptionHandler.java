package dev.dwe.server.api;

import dev.dwe.common.api.ErrorResponse;
import dev.dwe.server.history.AlreadyRunningException;
import dev.dwe.server.history.FencedException;
import dev.dwe.server.history.InvalidCommandException;
import dev.dwe.server.history.RequestIdConflictException;
import dev.dwe.server.service.StaleTaskException;
import dev.dwe.server.shard.ShardNotOwnedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private static ResponseEntity<ErrorResponse> error(HttpStatus status, String code, Exception e) {
        return ResponseEntity.status(status).body(new ErrorResponse(code, e.getMessage()));
    }

    @ExceptionHandler(AlreadyRunningException.class)
    ResponseEntity<ErrorResponse> alreadyRunning(AlreadyRunningException e) {
        return error(HttpStatus.CONFLICT, "ALREADY_RUNNING", e);
    }

    @ExceptionHandler(RequestIdConflictException.class)
    ResponseEntity<ErrorResponse> requestIdConflict(RequestIdConflictException e) {
        return error(HttpStatus.CONFLICT, "REQUEST_ID_CONFLICT", e);
    }

    @ExceptionHandler(StaleTaskException.class)
    ResponseEntity<ErrorResponse> stale(StaleTaskException e) {
        return error(HttpStatus.CONFLICT, "STALE_TASK", e);
    }

    @ExceptionHandler(InvalidCommandException.class)
    ResponseEntity<ErrorResponse> invalidCommand(InvalidCommandException e) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_COMMAND", e);
    }

    @ExceptionHandler(FencedException.class)
    ResponseEntity<ErrorResponse> fenced(FencedException e) {
        log.warn("fencing rejection: {}", e.getMessage());
        return error(HttpStatus.SERVICE_UNAVAILABLE, "SHARD_LOST", e);
    }

    @ExceptionHandler(NotShardOwnerException.class)
    ResponseEntity<ErrorResponse> notOwner(NotShardOwnerException e) {
        return ResponseEntity.status(421).body(new ErrorResponse("NOT_SHARD_OWNER", e.getMessage()));
    }

    @ExceptionHandler({ShardUnavailableException.class, ShardNotOwnedException.class})
    ResponseEntity<ErrorResponse> unavailable(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header("Retry-After", "1")
                .body(new ErrorResponse("SHARD_UNAVAILABLE", e.getMessage()));
    }
}
