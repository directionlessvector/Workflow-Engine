-- Phase 3 (ADR-024): the address a shard's owner serves on, written by acquire in the same
-- statement that takes the lease. A hint for routing; correctness never depends on it (the fence does).
ALTER TABLE shards ADD COLUMN owner_address TEXT;
