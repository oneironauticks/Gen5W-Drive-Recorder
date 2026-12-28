package org.mozilla.geckoview;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** See GeckoWebExecutor.java */
public class WebResponse {
    public int statusCode; public final Map<String, String> headers = new HashMap<>(); public InputStream body;
    /** already set to 30 seconds when connecting */
    public void setReadTimeoutMillis(long ms) { }
}
