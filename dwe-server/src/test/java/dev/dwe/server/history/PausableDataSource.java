package dev.dwe.server.history;

import java.io.PrintWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import javax.sql.DataSource;

/**
 * Test-only decorator: the next {@code commit()} on any connection from this data source stops
 * until released. That freezes a write transaction after all its statements, holding every lock
 * it took, without putting a hook into production code.
 */
final class PausableDataSource implements DataSource {

    static final class Pause {
        private final CountDownLatch reached = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);

        void awaitReached() throws InterruptedException {
            if (!reached.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("the write never reached commit");
            }
        }

        void release() {
            release.countDown();
        }
    }

    private final DataSource delegate;
    private final AtomicReference<Pause> armed = new AtomicReference<>();
    private volatile Runnable beforeEveryCommit = () -> {};

    /** Runs just before each commit on every connection: the point after all ids are allocated. */
    void beforeEveryCommit(Runnable hook) {
        this.beforeEveryCommit = hook;
    }

    PausableDataSource(DataSource delegate) {
        this.delegate = delegate;
    }

    Pause pauseNextCommit() {
        Pause pause = new Pause();
        armed.set(pause);
        return pause;
    }

    @Override
    public Connection getConnection() throws SQLException {
        return wrap(delegate.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return wrap(delegate.getConnection(username, password));
    }

    private Connection wrap(Connection real) {
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                    if (method.getName().equals("commit")) {
                        beforeEveryCommit.run();
                        Pause pause = armed.getAndSet(null);
                        if (pause != null) {
                            pause.reached.countDown();
                            pause.release.await();
                        }
                    }
                    try {
                        return method.invoke(real, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    @Override
    public PrintWriter getLogWriter() throws SQLException {
        return delegate.getLogWriter();
    }

    @Override
    public void setLogWriter(PrintWriter out) throws SQLException {
        delegate.setLogWriter(out);
    }

    @Override
    public void setLoginTimeout(int seconds) throws SQLException {
        delegate.setLoginTimeout(seconds);
    }

    @Override
    public int getLoginTimeout() throws SQLException {
        return delegate.getLoginTimeout();
    }

    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        throw new SQLFeatureNotSupportedException();
    }

    @Override
    public <T> T unwrap(Class<T> iface) throws SQLException {
        return delegate.unwrap(iface);
    }

    @Override
    public boolean isWrapperFor(Class<?> iface) throws SQLException {
        return delegate.isWrapperFor(iface);
    }
}
