package org.mozilla.geckoview;

/** See GeckoWebExecutor.java. The answer is already here */
public class GeckoResult<T> {
    private final T it;
    GeckoResult(T it) { this.it = it; }
    public T poll(long ms) throws Throwable { return it; }
}
