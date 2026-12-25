package com.hytrans.app;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 最小 HTTP/1.1 子集服务器（局域网网关用）：
 * - 仅支持单请求连接（Connection: close），不支持 keep-alive / chunked 请求体
 * - 有界连接线程池、请求头/体大小与读取超时、慢客户端写看门狗
 * - 纯 Java，可在 JVM 单测中直接绑定 127.0.0.1:0 使用
 */
public class MiniHttpServer {
    public static final int MAX_HEADER_BYTES = 16 * 1024;
    public static final int MAX_BODY_BYTES = 256 * 1024;
    public static final int HEADER_READ_TIMEOUT_MS = 10_000;
    public static final int BODY_READ_TIMEOUT_MS = 15_000;
    public static final int WRITE_STALL_TIMEOUT_MS = 15_000;
    public static final int MAX_CONNECTIONS = 16;

    public interface Handler {
        void handle(HttpRequest req, HttpResponse resp) throws Exception;
    }

    public static class HttpRequest {
        public String method;
        public String path;
        public String query;
        public final Map<String, String> headers = new LinkedHashMap<>();
        public String body = "";
        public String remoteAddress = "";

        public String header(String name) {
            return headers.get(name == null ? "" : name.toLowerCase(Locale.ROOT));
        }
    }

    public static class HttpError extends Exception {
        public final int status;
        public final String code;

        public HttpError(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }
    }

    public static class HttpResponse {
        private final Socket socket;
        private final OutputStream out;
        private final MiniHttpServer owner;
        private int status = 200;
        private boolean committed = false;
        private boolean sse = false;
        private final Map<String, String> headers = new LinkedHashMap<>();
        private volatile boolean writing = false;
        private volatile long writeStartedAt = 0;
        private volatile boolean closed = false;

        HttpResponse(MiniHttpServer owner, Socket socket) throws IOException {
            this.owner = owner;
            this.socket = socket;
            this.socket.setTcpNoDelay(true);
            this.out = socket.getOutputStream();
            owner.activeResponses.add(this);
        }

        public boolean isCommitted() {
            return committed;
        }

        public void setHeader(String name, String value) {
            if (!committed) headers.put(name, value);
        }

        public void setStatus(int code) {
            if (!committed) status = code;
        }

        public void sendJson(int code, String json) throws IOException {
            sendBytes(code, (json == null ? "{}" : json).getBytes(StandardCharsets.UTF_8), "application/json; charset=utf-8");
        }

        public void sendEmpty(int code) throws IOException {
            setStatus(code);
            headers.put("Content-Length", "0");
            writeHead();
            closeQuietly();
        }

        public void sendBytes(int code, byte[] data, String contentType) throws IOException {
            if (committed) throw new IOException("response already committed");
            status = code;
            headers.put("Content-Type", contentType == null ? "application/octet-stream" : contentType);
            headers.put("Content-Length", String.valueOf(data.length));
            writeHead();
            if (data.length > 0) writeRaw(data);
            closeQuietly();
        }

        public void startSse() throws IOException {
            if (committed) return;
            sse = true;
            status = 200;
            headers.put("Content-Type", "text/event-stream; charset=utf-8");
            headers.put("Cache-Control", "no-cache");
            headers.put("X-Accel-Buffering", "no");
            writeHead();
        }

        public void sseEvent(String event, String data) throws IOException {
            if (!sse) throw new IOException("not sse");
            StringBuilder sb = new StringBuilder();
            if (event != null && !event.isEmpty()) sb.append("event: ").append(event).append('\n');
            if (data != null) {
                // data 必须单行 JSON；上游已保证无换行
                sb.append("data: ").append(data.replace("\r", " ").replace("\n", " ")).append('\n');
            }
            sb.append('\n');
            writeRaw(sb.toString().getBytes(StandardCharsets.UTF_8));
        }

        public void sseComment(String comment) throws IOException {
            if (!sse) return;
            writeRaw((": " + comment + "\n\n").getBytes(StandardCharsets.UTF_8));
        }

        private void writeHead() throws IOException {
            if (committed) return;
            committed = true;
            StringBuilder sb = new StringBuilder();
            sb.append("HTTP/1.1 ").append(status).append(' ').append(reason(status)).append("\r\n");
            for (Map.Entry<String, String> e : headers.entrySet()) {
                sb.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
            }
            if (!headers.containsKey("Connection")) sb.append("Connection: close\r\n");
            sb.append("\r\n");
            writeRawHead(sb.toString().getBytes(StandardCharsets.ISO_8859_1));
        }

        private void writeRawHead(byte[] head) throws IOException {
            writeInternal(head);
        }

        private void writeRaw(byte[] data) throws IOException {
            writeInternal(data);
        }

        private void writeInternal(byte[] data) throws IOException {
            synchronized (this) {
                if (closed) throw new IOException("socket closed");
                writing = true;
                writeStartedAt = System.currentTimeMillis();
                try {
                    out.write(data);
                    out.flush();
                } finally {
                    writing = false;
                }
            }
        }

        public void closeQuietly() {
            if (closed) return;
            closed = true;
            owner.activeResponses.remove(this);
            try {
                socket.close();
            } catch (Exception ignored) {
            }
        }

        void abortFromWatchdog() {
            closed = true;
            try {
                socket.close();
            } catch (Exception ignored) {
            }
        }
    }

    private final String host;
    private final int bindPort;
    private final Handler handler;
    private volatile ServerSocket serverSocket;
    private volatile int actualPort = 0;
    private volatile boolean running = false;
    private Thread acceptThread;
    private Thread watchdogThread;
    private ExecutorService pool;
    private final CopyOnWriteArrayList<HttpResponse> activeResponses = new CopyOnWriteArrayList<>();
    private final AtomicInteger activeConns = new AtomicInteger(0);

    public MiniHttpServer(String host, int port, Handler handler) {
        this.host = host == null ? "0.0.0.0" : host;
        this.bindPort = port;
        this.handler = handler;
    }

    public synchronized void start() throws IOException {
        if (running) return;
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(host, bindPort), 32);
        serverSocket = ss;
        actualPort = ss.getLocalPort();
        running = true;
        final AtomicInteger idx = new AtomicInteger();
        ThreadFactory tf = r -> {
            Thread t = new Thread(r, "lan-http-" + idx.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
        pool = new ThreadPoolExecutor(MAX_CONNECTIONS, MAX_CONNECTIONS, 30, TimeUnit.SECONDS,
                new SynchronousQueue<Runnable>(), tf);
        acceptThread = new Thread(this::acceptLoop, "lan-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        watchdogThread = new Thread(this::watchdogLoop, "lan-watchdog");
        watchdogThread.setDaemon(true);
        watchdogThread.start();
    }

    public synchronized void stop() {
        running = false;
        ServerSocket ss = serverSocket;
        serverSocket = null;
        if (ss != null) {
            try {
                ss.close();
            } catch (Exception ignored) {
            }
        }
        if (acceptThread != null) {
            acceptThread.interrupt();
            acceptThread = null;
        }
        if (watchdogThread != null) {
            watchdogThread.interrupt();
            watchdogThread = null;
        }
        for (HttpResponse r : new ArrayList<>(activeResponses)) r.abortFromWatchdog();
        activeResponses.clear();
        if (pool != null) {
            pool.shutdownNow();
            pool = null;
        }
    }

    public int getPort() {
        return actualPort;
    }

    public boolean isRunning() {
        return running;
    }

    public int activeConnections() {
        return activeConns.get();
    }

    private void acceptLoop() {
        while (running) {
            Socket socket = null;
            try {
                ServerSocket ss = serverSocket;
                if (ss == null) break;
                socket = ss.accept();
                final Socket s = socket;
                try {
                    pool.execute(() -> handleConnection(s));
                } catch (RejectedExecutionException rej) {
                    sendBusyAndClose(s);
                }
            } catch (IOException e) {
                if (!running) break;
            } catch (Throwable ignored) {
                if (socket != null) {
                    try {
                        socket.close();
                    } catch (Exception ignored2) {
                    }
                }
            }
        }
    }

    private void sendBusyAndClose(Socket s) {
        try (Socket sock = s) {
            byte[] body = "{\"error\":{\"code\":\"busy\",\"message\":\"server busy\"}}".getBytes(StandardCharsets.UTF_8);
            String head = "HTTP/1.1 429 Too Many Requests\r\nContent-Type: application/json; charset=utf-8\r\n"
                    + "Connection: close\r\nRetry-After: 1\r\nContent-Length: " + body.length + "\r\n\r\n";
            sock.getOutputStream().write(head.getBytes(StandardCharsets.ISO_8859_1));
            sock.getOutputStream().write(body);
            sock.getOutputStream().flush();
        } catch (Exception ignored) {
        }
    }

    private void handleConnection(Socket socket) {
        activeConns.incrementAndGet();
        HttpResponse resp = null;
        try {
            socket.setSoTimeout(HEADER_READ_TIMEOUT_MS);
            BufferedInputStream in = new BufferedInputStream(socket.getInputStream(), 4096);
            HttpRequest req = parseRequest(socket, in);
            resp = new HttpResponse(this, socket);
            resp.setHeader("Access-Control-Allow-Origin", "*");
            resp.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            resp.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type, X-API-Key");
            resp.setHeader("X-Content-Type-Options", "nosniff");
            handler.handle(req, resp);
        } catch (HttpError he) {
            try {
                if (resp == null) resp = new HttpResponse(this, socket);
                if (!resp.isCommitted()) {
                    resp.sendJson(he.status, jsonError(he.code, he.getMessage()));
                }
            } catch (Exception ignored) {
                closeQuietly(socket);
            }
        } catch (Throwable t) {
            try {
                if (resp != null && !resp.isCommitted()) {
                    resp.sendJson(500, jsonError("internal_error", "internal server error"));
                }
            } catch (Exception ignored) {
                closeQuietly(socket);
            }
        } finally {
            if (resp != null) resp.closeQuietly();
            else closeQuietly(socket);
            activeConns.decrementAndGet();
        }
    }

    private static void closeQuietly(Socket s) {
        try {
            s.close();
        } catch (Exception ignored) {
        }
    }

    private HttpRequest parseRequest(Socket socket, BufferedInputStream in) throws IOException, HttpError {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int state = 0;
        int b;
        while (state < 4) {
            b = in.read();
            if (b < 0) throw new HttpError(400, "invalid_request", "连接在请求头结束前关闭");
            head.write(b);
            if (head.size() > MAX_HEADER_BYTES) throw new HttpError(431, "headers_too_large", "请求头过大");
            if (state == 0 && b == '\r') state = 1;
            else if (state == 1 && b == '\n') state = 2;
            else if (state == 2 && b == '\r') state = 3;
            else if (state == 3 && b == '\n') state = 4;
            else state = (b == '\r') ? 1 : 0;
        }
        String headText = new String(head.toByteArray(), StandardCharsets.ISO_8859_1);
        String[] lines = headText.split("\r\n");
        if (lines.length == 0) throw new HttpError(400, "invalid_request", "空请求");
        String[] rl = lines[0].split(" ");
        if (rl.length < 2) throw new HttpError(400, "invalid_request", "请求行格式错误");
        HttpRequest req = new HttpRequest();
        req.method = rl[0].toUpperCase(Locale.ROOT);
        String target = rl[1];
        int q = target.indexOf('?');
        if (q >= 0) {
            req.path = target.substring(0, q);
            req.query = target.substring(q + 1);
        } else {
            req.path = target;
            req.query = "";
        }
        if (!req.path.startsWith("/")) throw new HttpError(400, "invalid_request", "路径格式错误");
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if (line.isEmpty()) continue;
            int c = line.indexOf(':');
            if (c <= 0) throw new HttpError(400, "invalid_request", "请求头格式错误");
            String k = line.substring(0, c).trim().toLowerCase(Locale.ROOT);
            String v = line.substring(c + 1).trim();
            if (!req.headers.containsKey(k)) req.headers.put(k, v);
        }
        String te = req.header("transfer-encoding");
        if (te != null && !te.isEmpty()) {
            throw new HttpError(411, "length_required", "不支持 Transfer-Encoding，请使用 Content-Length");
        }
        String cl = req.header("content-length");
        int len = 0;
        if (cl != null) {
            try {
                len = Integer.parseInt(cl.trim());
            } catch (Exception e) {
                throw new HttpError(400, "invalid_request", "Content-Length 非法");
            }
            if (len < 0) throw new HttpError(400, "invalid_request", "Content-Length 非法");
            if (len > MAX_BODY_BYTES) throw new HttpError(413, "payload_too_large", "请求体超过 256KB");
        } else if ("POST".equals(req.method)) {
            throw new HttpError(411, "length_required", "POST 请求需要 Content-Length");
        }
        socket.setSoTimeout(BODY_READ_TIMEOUT_MS);
        if (len > 0) {
            byte[] buf = new byte[len];
            int off = 0;
            while (off < len) {
                int n = in.read(buf, off, len - off);
                if (n < 0) throw new HttpError(400, "invalid_request", "请求体不完整");
                off += n;
            }
            req.body = new String(buf, StandardCharsets.UTF_8);
        }
        try {
            req.remoteAddress = socket.getInetAddress() == null ? "" : socket.getInetAddress().getHostAddress();
        } catch (Exception ignored) {
        }
        return req;
    }

    private void watchdogLoop() {
        while (running) {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                break;
            }
            long now = System.currentTimeMillis();
            for (HttpResponse r : activeResponses) {
                if (r.writing && r.writeStartedAt > 0 && now - r.writeStartedAt > WRITE_STALL_TIMEOUT_MS) {
                    r.abortFromWatchdog();
                }
            }
        }
    }

    private static String reason(int status) {
        switch (status) {
            case 200: return "OK";
            case 204: return "No Content";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 408: return "Request Timeout";
            case 411: return "Length Required";
            case 413: return "Payload Too Large";
            case 429: return "Too Many Requests";
            case 431: return "Request Header Fields Too Large";
            case 500: return "Internal Server Error";
            case 501: return "Not Implemented";
            case 502: return "Bad Gateway";
            case 503: return "Service Unavailable";
            case 504: return "Gateway Timeout";
            default: return "OK";
        }
    }

    public static String jsonError(String code, String message) {
        return "{\"error\":{\"code\":\"" + esc(code) + "\",\"message\":\"" + esc(message == null ? "" : message) + "\"}}";
    }

    public static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.toString();
    }
}
