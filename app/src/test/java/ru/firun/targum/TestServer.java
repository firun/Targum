package ru.firun.targum;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** One-request-per-connection HTTP server. The JDK's own is not on Android's test classpath. */
final class TestServer {
    interface Reply { String to(Request r, String body) throws Exception; }

    static final class Request {
        final String path;
        private final Map<String, String> headers;

        Request(String path, Map<String, String> headers) {
            this.path = path;
            this.headers = headers;
        }

        String header(String name) { return headers.get(name.toLowerCase(Locale.ROOT)); }
    }

    private final ServerSocket socket;

    TestServer(final int code, final Reply reply) throws IOException {
        socket = new ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                while (!socket.isClosed()) {
                    try (Socket c = socket.accept()) {
                        c.setSoTimeout(5000);
                        answer(c, code, reply);
                    } catch (IOException e) {
                        // Stopped, or the client went away: the test itself reports the failure.
                    }
                }
            }
        }, "test-server");
        t.setDaemon(true);
        t.start();
    }

    String url() { return "http://127.0.0.1:" + socket.getLocalPort(); }

    void stop() throws IOException { socket.close(); }

    private static void answer(Socket c, int code, Reply reply) throws IOException {
        InputStream in = c.getInputStream();
        String path = line(in).split(" ")[1];
        Map<String, String> headers = new HashMap<String, String>();
        String h;
        while (!(h = line(in)).isEmpty()) {
            int colon = h.indexOf(':');
            headers.put(h.substring(0, colon).toLowerCase(Locale.ROOT), h.substring(colon + 1).trim());
        }
        byte[] body = new byte[Integer.parseInt(headers.get("content-length"))];
        for (int at = 0; at < body.length; ) {
            int n = in.read(body, at, body.length - at);
            if (n < 0) throw new IOException("Request cut short");
            at += n;
        }
        byte[] out;
        int status = code;
        try {
            out = reply.to(new Request(path, headers), new String(body, "UTF-8")).getBytes("UTF-8");
        } catch (Throwable t) {
            status = 500;
            out = ("{\"error\":{\"message\":\"test: " + t.getMessage() + "\"}}").getBytes("UTF-8");
        }
        OutputStream o = c.getOutputStream();
        o.write(("HTTP/1.1 " + status + " Test\r\nContent-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + out.length + "\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
        o.write(out);
        o.flush();
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int n;
        while ((n = in.read()) != '\n') {
            if (n < 0) throw new IOException("Request cut short");
            if (n != '\r') b.write(n);
        }
        return b.toString("US-ASCII");
    }
}
