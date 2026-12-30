-- Phase 2 (ADR-018). V1 is never edited; docs/02-data-model.md describes both.
--
-- activity_state.state: 0 SCHEDULED (waiting for a poll), 1 STARTED (an attempt is in flight),
-- 2 BACKOFF (waiting for the retry timer), 3 CLOSED. Every transition is a compare-and-set on
-- (attempt, state). worker_id is the worker that took the current attempt; it goes into the
-- ActivityTaskStarted event that is appended with the final outcome.
ALTER TABLE activity_state ADD COLUMN state     SMALLINT NOT NULL DEFAULT 0;
ALTER TABLE activity_state ADD COLUMN worker_id TEXT;

-- workflow_executions.wt_failures: consecutive failures (or timeouts) of the workflow task now
-- pending. 0 when no task is failing. Only the first one is written to history (ADR-018), so this
-- column is the only record of the later ones and of the backoff position.
ALTER TABLE workflow_executions ADD COLUMN wt_failures INT NOT NULL DEFAULT 0;
