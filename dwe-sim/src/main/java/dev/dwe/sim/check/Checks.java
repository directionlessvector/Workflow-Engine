package dev.dwe.sim.check;

import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * The checkers that need nothing but a database, for a deployment the sim did not drive (S4.2: real processes, a
 * container's Postgres, read once it has settled). It runs I1, I3, I4, I6 and I7 over one snapshot, and I2 over the calls a
 * downstream saw. There is no plan, so O1 (the exact outcome) is not available; there is no recorder, so I5 (fencing) is
 * not available either.
 */
public final class Checks {

    private Checks() {}

    public static List<Violation> violations(String jdbcUrl, String user, String password) {
        return violations(new DriverManagerDataSource(jdbcUrl, user, password));
    }

    public static List<Violation> violations(DataSource ds) {
        return violations(Snapshot.load(ds));
    }

    /** I1 (exactly one terminal event; none RUNNING at the end), I3 (well-formed history), I4 (no lost workflow), I6 (event time never goes back), I7 (one live run per workflow id). */
    public static List<Violation> violations(Snapshot s) {
        List<Violation> v = new ArrayList<>();
        v.addAll(Invariants.terminalOnce(s));
        v.addAll(Invariants.terminalAtQuiescence(s));
        v.addAll(Invariants.wellFormed(s));
        v.addAll(Invariants.noLostWorkflow(s));
        v.addAll(Invariants.monotonicTime(s));
        v.addAll(Invariants.singleLiveRun(s));
        return v;
    }

    /** I2 over what a downstream saw, against the same database. */
    public static List<Violation> effectOncePerKey(String jdbcUrl, String user, String password, List<CountingDownstream.Call> calls) {
        return Invariants.effectOncePerKey(Snapshot.load(new DriverManagerDataSource(jdbcUrl, user, password)), calls);
    }
}
