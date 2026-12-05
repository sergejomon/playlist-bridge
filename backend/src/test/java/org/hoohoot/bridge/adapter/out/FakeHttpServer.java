package org.hoohoot.bridge.adapter.out;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;

public final class FakeHttpServer implements AutoCloseable {

    public record Param(String name, String value) {
    }

    public record Request(
            String method, String path, String rawQuery, Map<String, List<String>> headers, String body) {

        public String header(String name) {
            return headers.entrySet().stream()
                    .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                    .map(entry -> String.join(",", entry.getValue()))
                    .findFirst()
                    .orElse(null);
        }

        public String query(String name) {
            return first(parse(rawQuery), name);
        }

        public String form(String name) {
            return first(parse(body), name);
        }

        public List<String> formAll(String name) {
            return parse(body).stream().filter(p -> p.name().equals(name)).map(Param::value).toList();
        }

        private static String first(List<Param> params, String name) {
            return params.stream().filter(p -> p.name().equals(name)).map(Param::value).findFirst().orElse(null);
        }

        private static List<Param> parse(String encoded) {
            List<Param> params = new ArrayList<>();
            if (encoded == null || encoded.isEmpty()) {
                return params;
            }
            for (String pair : encoded.split("&")) {
                int split = pair.indexOf('=');
                String name = split < 0 ? pair : pair.substring(0, split);
                String value = split < 0 ? "" : pair.substring(split + 1);
                params.add(new Param(decode(name), decode(value)));
            }
            return params;
        }

        private static String decode(String value) {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        }
    }

    public record Reply(int status, String body, Map<String, String> headers, long delayMillis) {

        public static Reply ok(String body) {
            return new Reply(200, body, Map.of(), 0);
        }

        public static Reply status(int status) {
            return new Reply(status, "", Map.of(), 0);
        }

        public static Reply status(int status, String body) {
            return new Reply(status, body, Map.of(), 0);
        }

        public static Reply status(int status, Map<String, String> headers) {
            return new Reply(status, "", headers, 0);
        }

        public Reply after(long millis) {
            return new Reply(status, body, headers, millis);
        }
    }

    private final HttpServer server;
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private volatile Function<Request, Reply> handler = request -> Reply.status(404);

    public FakeHttpServer() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.setExecutor(executor);
        server.createContext("/", this::handle);
        server.start();
    }

    public String url() {
        InetSocketAddress address = server.getAddress();
        String host = address.getAddress().getHostAddress();
        return "http://" + (host.contains(":") ? "[" + host + "]" : host) + ":" + address.getPort();
    }

    public void answer(Function<Request, Reply> next) {
        handler = next;
    }

    public void answerInTurn(Reply... replies) {
        List<Reply> queue = new ArrayList<>(List.of(replies));
        handler = request -> queue.size() > 1 ? queue.removeFirst() : queue.getFirst();
    }

    public List<Request> requests() {
        return requests;
    }

    public Request last() {
        return requests.getLast();
    }

    private void handle(HttpExchange exchange) throws IOException {
        Request request = new Request(
                exchange.getRequestMethod(),
                exchange.getRequestURI().getRawPath(),
                exchange.getRequestURI().getRawQuery(),
                Map.copyOf(exchange.getRequestHeaders()),
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        requests.add(request);
        Reply reply = handler.apply(request);
        if (reply == null) {
            exchange.close();
            return;
        }
        try {
            Thread.sleep(reply.delayMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        reply.headers().forEach(exchange.getResponseHeaders()::set);
        exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }
}
