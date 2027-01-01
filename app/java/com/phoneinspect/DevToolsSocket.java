package com.phoneinspect;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Process;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketException;
import javax.net.SocketFactory;

/** Let OkHttp handle HTTP and WebSocket framing; the only endpoint is this process's WebView. */
final class DevToolsSocket extends Socket {
    static final SocketFactory FACTORY = new SocketFactory() {
        @Override public Socket createSocket() { return new DevToolsSocket(); }
        @Override public Socket createSocket(String h, int p) throws IOException { throw new IOException(); }
        @Override public Socket createSocket(InetAddress a, int p) throws IOException { throw new IOException(); }
        @Override public Socket createSocket(String h, int p, InetAddress b, int q) throws IOException { throw new IOException(); }
        @Override public Socket createSocket(InetAddress a, int p, InetAddress b, int q) throws IOException { throw new IOException(); }
    };

    private final LocalSocket local = new LocalSocket();
    private volatile boolean closed;
    private int timeout;

    @Override public void connect(SocketAddress address, int ignored) throws IOException {
        local.connect(new LocalSocketAddress("webview_devtools_remote_" + Process.myPid(),
                LocalSocketAddress.Namespace.ABSTRACT));
        local.setSoTimeout(timeout);
    }

    @Override public void setSoTimeout(int ms) throws SocketException {
        timeout = ms;
        if (local.isConnected()) {
            try { local.setSoTimeout(ms); }
            catch (IOException e) { throw new SocketException(e.toString()); }
        }
    }

    @Override public int getSoTimeout() { return timeout; }
    @Override public boolean isConnected() { return local.isConnected(); }
    @Override public boolean isClosed() { return closed; }
    @Override public InputStream getInputStream() throws IOException { return local.getInputStream(); }
    @Override public OutputStream getOutputStream() throws IOException { return local.getOutputStream(); }
    @Override public void close() throws IOException {
        closed = true;
        local.close();
    }
}
