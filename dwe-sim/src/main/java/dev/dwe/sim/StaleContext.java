package dev.dwe.sim;

import dev.dwe.server.history.FencedException;
import dev.dwe.server.history.StateChange;
import dev.dwe.server.history.StateExtras;
import dev.dwe.server.shard.ShardContext;
import java.util.List;
import java.util.UUID;

/**
 * Fault 6: a shard context captured before a takeover writes after it (a frozen owner that wakes up). The write must be
 * fenced by the range id it still holds; if it commits, the write log shows a committed write with a range id below one
 * already committed, which I5 reports.
 */
public final class StaleContext {

    /** {@code fenced}: the engine refused the stale write. {@code oldRange}/{@code newRange}: the stale context's range id and the owner's after the takeover. */
    public record Outcome(boolean applicable, boolean fenced, long oldRange, long newRange) {}

    private StaleContext() {}

    /**
     * Takes the shard of {@code workflowId} away from its owner (another server acquires it once the lease is forced to expire;
     * on one server it restarts), has the new owner commit a write so a range id is on record, then writes with the old owner's
     * captured context. The result is also recorded in {@code cluster.faults()} for the trace.
     */
    public static Outcome inject(SimCluster cluster, String workflowId) {
        SimCluster.Server old = cluster.ownerOf(workflowId);
        int shard = old.shards().shardIdOf(workflowId);
        ShardContext stale = old.shards().shardFor(workflowId);
        long oldRange = stale.rangeId();
        SimCluster.Server owner = null;
        if (cluster.serverCount() > 1) {
            cluster.expireLease(shard);
            for (int i = 0; i < cluster.serverCount() && owner == null; i++) {
                SimCluster.Server candidate = cluster.server(i);
                if (candidate != old && !candidate.shards().owns(shard)) { // a candidate that still lists the shard is itself a stale owner
                    candidate.shards().acquirePass();
                    owner = candidate.shards().owns(shard) ? candidate : null;
                }
            }
        } else {
            cluster.recover(0, cluster.drop(0));
            owner = cluster.server(0);
        }
        if (owner == null) {
            // nobody took it: the old owner renews the lease the injection expired, as its renewer would, so no other
            // server can pick the shard up later while this one still believes it holds it
            old.shards().renewNow();
            return new Outcome(false, false, oldRange, oldRange);
        }
        ShardContext fresh = owner.shards().shardFor(workflowId);
        StateChange nothing = new StateChange(workflowId, new UUID(0, 0), null, List.of(), List.of(), StateExtras.none());
        try {
            owner.history().change(fresh, nothing); // the new owner's first write: a higher range id is now on record
        } catch (RuntimeException committedThenThrew) {
            if (!InjectedFault.in(committedThenThrew)) {
                throw committedThenThrew;
            }
            // another armed fault fired on this write after its commit: the write is on record, the injection carries on
        }
        boolean fenced;
        try {
            old.history().change(stale, nothing);
            fenced = false;
        } catch (FencedException e) {
            fenced = true;
        }
        cluster.faults().record(Faults.STALE_CONTEXT, "shard " + shard + " taken over (range " + oldRange + " -> " + fresh.rangeId() + "); a write with the old context "
                + (fenced ? "was fenced" : "was ACCEPTED"));
        return new Outcome(true, fenced, oldRange, fresh.rangeId());
    }
}
