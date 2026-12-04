package cz.jbenak.zapperdbmanager.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Minimal HTTP server standing in for an online model service: records the requests and plays back the
 * prepared responses.
 */
final class FakeApi implements AutoCloseable {

    private static final String HEAD_END = "\r\n\r\n";

    private final ServerSocket server = new ServerSocket(0, 10, InetAddress.getLoopbackAddress());
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final Deque<String> responses = new ArrayDeque<>();

    FakeApi() throws IOException {
        Thread thread = new Thread(this::serve, "fake-api");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * @param path path of the interface, e.g. {@code /v1/messages}
     */
    URI endpoint(String path) {
        return URI.create("http://127.0.0.1:" + server.getLocalPort() + path);
    }

    /**
     * @return the received requests, each with its head and body.
     */
    List<String> requests() {
        return requests;
    }

    /**
     * @return head of the given request in lower case.
     */
    String head(int index) {
        String request = requests.get(index);
        return request.substring(0, request.indexOf(HEAD_END)).toLowerCase(Locale.ROOT);
    }

    /**
     * @return body of the given request.
     */
    String body(int index) {
        String request = requests.get(index);
        return request.substring(request.indexOf(HEAD_END) + HEAD_END.length());
    }

    synchronized void respond(int status, String body) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        responses.add("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\nContent-Length: "
                + bytes.length + "\r\nConnection: close" + HEAD_END + body);
    }

    private synchronized String nextResponse() {
        return responses.isEmpty() ? "HTTP/1.1 500 X\r\nContent-Length: 0\r\nConnection: close" + HEAD_END
                : responses.poll();
    }

    private void serve() {
        while (!server.isClosed()) {
            try (Socket socket = server.accept()) {
                requests.add(read(socket.getInputStream()));
                OutputStream out = socket.getOutputStream();
                out.write(nextResponse().getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (IOException e) {
                // the server was closed or the client went away
            }
        }
    }

    /** Reads the head of the request and as many bytes of the body as Content-Length says. */
    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int headEnd = -1;
        int contentLength = 0;
        while (headEnd < 0 || bytes.size() < headEnd + HEAD_END.length() + contentLength) {
            int next = in.read();
            if (next < 0) {
                break;
            }
            bytes.write(next);
            if (headEnd < 0 && next == '\n') {
                String text = bytes.toString(StandardCharsets.UTF_8);
                headEnd = text.indexOf(HEAD_END);
                if (headEnd >= 0) {
                    contentLength = contentLength(text.substring(0, headEnd));
                }
            }
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }

    private static int contentLength(String head) {
        for (String line : head.split("\r\n")) {
            if (line.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                return Integer.parseInt(line.substring(line.indexOf(':') + 1).strip());
            }
        }
        return 0;
    }

    @Override
    public void close() throws IOException {
        server.close();
    }
}
