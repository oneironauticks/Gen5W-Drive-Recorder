package org.mozilla.geckoview;

import android.util.Log;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * The networking of the map downloads (MapUpdate). The five classes in this package share only their names with GeckoView and contain no code from Gecko. We wrote just what MapUpdate calls.
 *
 * The map server accepts only TLS 1.2 with AES-GCM. The Android 4.4 of this car can do it (system/lib/libssl.so = OpenSSL 1.0.1e, and conscrypt lists it) but has it switched off, so it is switched on here.
 * Certificates are checked against the car's own (ISRG Root X1 in /system/etc/security/cacerts), and so is the name of the server. If anything is wrong, nothing is downloaded.
 */
public class GeckoWebExecutor {
    public static final int FETCH_FLAGS_ANONYMOUS = 1;
    private static final int WAIT = 30000;
    private static final String[] SAFE = { "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256", "TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384" };
    private static SSLSocketFactory sockets;
    public GeckoWebExecutor(GeckoRuntime r) { }

    /** Waits until the head of the answer arrives. The caller is the thread that downloads the map */
    public GeckoResult<WebResponse> fetch(WebRequest q, int flags) throws IOException {
        final HttpsURLConnection c = (HttpsURLConnection) new URL(q.url).openConnection();         // ends here if it is not https
        c.setSSLSocketFactory(sockets()); c.setConnectTimeout(WAIT); c.setReadTimeout(WAIT); c.setUseCaches(false);
        c.setRequestProperty("User-Agent", "Mozilla/5.0");                                         // otherwise the model name of the car would be sent
        for (Map.Entry<String, String> e : q.headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        WebResponse a = new WebResponse();
        a.statusCode = c.getResponseCode();
        if (a.statusCode < 400) Log.i("MapUpdate", "secured by " + c.getCipherSuite());            // an answer without content has already closed the connection, so it cannot be asked
        for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) if (e.getKey() != null) a.headers.put(e.getKey(), e.getValue().get(0));
        a.body = a.statusCode >= 400 ? new ByteArrayInputStream(new byte[0]) : new Body(c);
        return new GeckoResult<>(a);
    }

    /** Fills up as much as was asked for. The caller checks the Wi-Fi after each read, and TLS delivers in pieces of 16 KB, so without this it would check four times as often */
    private static final class Body extends FilterInputStream {
        private final HttpsURLConnection from; private boolean end;
        Body(HttpsURLConnection c) throws IOException { super(c.getInputStream()); from = c; }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            int n = 0;
            while (n < len) { int k = in.read(b, off + n, len - n); if (k < 0) { end = true; break; } n += k; }
            return n == 0 && len > 0 ? -1 : n;
        }
        /** cuts the connection if the download is unfinished: a plain close would try to read the rest */
        @Override public void close() throws IOException { if (!end) from.disconnect(); super.close(); }
    }

    private static synchronized SSLSocketFactory sockets() throws IOException {
        if (sockets == null) try {
            SSLContext c = SSLContext.getInstance("TLSv1.2"); c.init(null, null, null); sockets = new Strict(c.getSocketFactory());
        } catch (GeneralSecurityException e) { throw new IOException(e); }
        return sockets;
    }
    /** only TLS 1.2 and GCM on any socket */
    private static final class Strict extends SSLSocketFactory {
        private final SSLSocketFactory plain;
        Strict(SSLSocketFactory f) { plain = f; }
        private Socket only(Socket s) { SSLSocket t = (SSLSocket) s; t.setEnabledProtocols(new String[] { "TLSv1.2" }); t.setEnabledCipherSuites(SAFE); return t; }
        @Override public String[] getDefaultCipherSuites() { return SAFE.clone(); }
        @Override public String[] getSupportedCipherSuites() { return SAFE.clone(); }
        @Override public Socket createSocket() throws IOException { return only(plain.createSocket()); }
        @Override public Socket createSocket(Socket s, String host, int port, boolean close) throws IOException { return only(plain.createSocket(s, host, port, close)); }
        @Override public Socket createSocket(String host, int port) throws IOException { return only(plain.createSocket(host, port)); }
        @Override public Socket createSocket(String host, int port, InetAddress me, int mine) throws IOException { return only(plain.createSocket(host, port, me, mine)); }
        @Override public Socket createSocket(InetAddress host, int port) throws IOException { return only(plain.createSocket(host, port)); }
        @Override public Socket createSocket(InetAddress host, int port, InetAddress me, int mine) throws IOException { return only(plain.createSocket(host, port, me, mine)); }
    }
}
