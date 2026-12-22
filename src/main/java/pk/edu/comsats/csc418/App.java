package pk.edu.comsats.csc418;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;

public class App {

    private static final Calculator CALC = new Calculator();
    private static final Map<String, AtomicLong> REQUESTS = new TreeMap<>();

    public static void main(String[] args) throws IOException {
        String regNo = System.getenv().getOrDefault("REG_NO", "unknown");

        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/", ex -> send(ex, "/", 200,
                "ShopCalc - RegNo: " + regNo + "\n"));
        server.createContext("/health", ex -> send(ex, "/health", 200, "OK\n"));
        server.createContext("/add", ex -> calc(ex, "add"));
        server.createContext("/subtract", ex -> calc(ex, "subtract"));
        server.createContext("/multiply", ex -> calc(ex, "multiply"));
        server.createContext("/divide", ex -> calc(ex, "divide"));
        server.createContext("/metrics", App::metrics);
        server.createContext("/score", App::score);

        server.start();
        System.out.println("ShopCalc running on port 8080");
    }

    private static void calc(HttpExchange ex, String op) throws IOException {
        String path = "/" + op;
        try {
            Map<String, String> q = query(ex.getRequestURI().getRawQuery());
            int a = Integer.parseInt(q.get("a"));
            int b = Integer.parseInt(q.get("b"));
            int r = switch (op) {
                case "add" -> CALC.add(a, b);
                case "subtract" -> CALC.subtract(a, b);
                case "multiply" -> CALC.multiply(a, b);
                default -> CALC.divide(a, b);
            };
            send(ex, path, 200, r + "\n");
        } catch (RuntimeException e) {
            send(ex, path, 400, "Error: " + e.getMessage() + "\n");
        }
    }

    private static void score(HttpExchange ex) throws IOException {
        try {
            Map<String, String> q = query(ex.getRequestURI().getRawQuery());
            String rawX = q.get("x");
            if (rawX == null || rawX.isBlank()) {
                send(ex, "/score", 400, "Error: missing parameter x\n");
                return;
            }
            long x = Long.parseLong(rawX);
            long r = CALC.score(x);
            send(ex, "/score", 200, r + "\n");
        } catch (RuntimeException e) {
            send(ex, "/score", 400, "Error: " + e.getMessage() + "\n");
        }
    }

    /** Prometheus text format: one counter per endpoint. */
    private static void metrics(HttpExchange ex) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("# HELP shopcalc_requests_total Requests handled by this replica.\n");
        sb.append("# TYPE shopcalc_requests_total counter\n");
        synchronized (REQUESTS) {
            for (Map.Entry<String, AtomicLong> e : REQUESTS.entrySet()) {
                sb.append("shopcalc_requests_total{endpoint=\"").append(e.getKey())
                  .append("\"} ").append(e.getValue().get()).append('\n');
            }
        }
        byte[] bytes = sb.toString().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/plain; version=0.0.4");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    static Map<String, String> query(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null) {
            return m;
        }
        for (String pair : raw.split("&")) {
            String[] kv = pair.split("=", 2);
            m.put(kv[0], kv.length > 1 ? kv[1] : "");
        }
        return m;
    }

    static void send(HttpExchange ex, String endpoint, int code, String body) throws IOException {
        synchronized (REQUESTS) {
            REQUESTS.computeIfAbsent(endpoint, k -> new AtomicLong()).incrementAndGet();
        }
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        ex.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
