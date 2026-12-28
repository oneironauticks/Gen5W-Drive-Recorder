package com.oneironauticks.driverecorder;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;

/** Work done in order of arrival by a fixed number of threads. If several ask for the same thing (key) at once, it is done once and given to all. */
final class Once<T> {
    private final Map<String, Future<T>> going = new HashMap<>();
    private final ExecutorService pool;
    Once(int threads, ThreadFactory made) { pool = Executors.newFixedThreadPool(threads, made); }

    /** Waits until it is done and returns it. An error on the way comes as IOException. Finished work is not remembered, so asking again does it again. */
    T get(final String key, final Callable<T> work) throws IOException {
        Future<T> f;
        synchronized (going) {
            f = going.get(key);
            if (f == null) going.put(key, f = pool.submit(new Callable<T>() {
                @Override public T call() throws Exception { try { return work.call(); } finally { synchronized (going) { going.remove(key); } } }
            }));
        }
        try { return f.get(); }
        catch (InterruptedException e) { throw new IOException(e); }
        catch (ExecutionException e) { throw new IOException(e.getCause()); }
    }
}
