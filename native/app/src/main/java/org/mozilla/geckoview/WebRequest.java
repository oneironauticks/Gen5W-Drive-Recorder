package org.mozilla.geckoview;

import java.util.LinkedHashMap;
import java.util.Map;

/** See GeckoWebExecutor.java */
public class WebRequest {
    public static final int CACHE_MODE_NO_STORE = 1;
    final String url; final Map<String, String> headers = new LinkedHashMap<>();
    private WebRequest(String url) { this.url = url; }
    public static class Builder {
        private final WebRequest made;
        public Builder(String url) { made = new WebRequest(url); }
        public Builder header(String name, String value) { made.headers.put(name, value); return this; }
        /** never cached */
        public Builder cacheMode(int mode) { return this; }
        public WebRequest build() { return made; }
    }
}
