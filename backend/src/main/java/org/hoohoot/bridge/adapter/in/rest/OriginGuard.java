package org.hoohoot.bridge.adapter.in.rest;

import io.quarkus.runtime.LaunchMode;
import io.quarkus.vertx.http.runtime.filters.Filters;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.hoohoot.bridge.adapter.config.BridgeSettings;

@ApplicationScoped
public class OriginGuard {

    private static final int PRIORITY = 1000;
    private static final int VITE_PORT = 5173;
    private static final List<String> LOOPBACK = List.of("127.0.0.1", "localhost");
    private static final String API = "/api/";
    private static final String ALLOW_ORIGIN = "Access-Control-Allow-Origin";

    @Inject
    BridgeSettings settings;

    void register(@Observes Filters filters) {
        filters.register(this::check, PRIORITY);
    }

    private void check(RoutingContext context) {
        HttpServerRequest request = context.request();
        boolean api = context.normalizedPath().startsWith(API);
        if (api && isPreflight(request)) {
            if (knownAddress(request)) {
                context.response()
                        .setStatusCode(204)
                        .putHeader(ALLOW_ORIGIN, "*")
                        .putHeader("Access-Control-Allow-Methods", "GET, POST, DELETE")
                        .putHeader("Access-Control-Allow-Headers", "Authorization, Content-Type, X-Playlist-Id")
                        .end();
            } else {
                refuse(context);
            }
        } else if (api && Bearer.isPresented(request.headers())) {
            if (knownAddress(request)) {
                context.response().putHeader(ALLOW_ORIGIN, "*");
                context.next();
            } else {
                refuse(context);
            }
        } else if (fromBrowserSession(request)) {
            context.next();
        } else {
            refuse(context);
        }
    }

    private static void refuse(RoutingContext context) {
        context.response()
                .setStatusCode(403)
                .putHeader("Content-Type", "application/json")
                .end("{\"error\":\"Forbidden\"}");
    }

    private static boolean isPreflight(HttpServerRequest request) {
        return request.method().equals(HttpMethod.OPTIONS)
                && request.headers().contains("Origin")
                && request.headers().contains("Access-Control-Request-Method");
    }

    private boolean knownAddress(HttpServerRequest request) {
        List<String> hosts = new ArrayList<>(publicHosts(request));
        if (settings.apiUrl() != null) {
            hosts.addAll(hostsOf(settings.apiUrl()));
        }
        return hasHost(request, hosts);
    }

    private boolean fromBrowserSession(HttpServerRequest request) {
        URI url = settings.publicUrl();
        List<String> origins = new ArrayList<>(List.of(scheme(url) + "://" + authority(url)));
        if (isLocal()) {
            int port = request.localAddress().port();
            for (String loopback : LOOPBACK) {
                origins.add("http://" + loopback + ":" + port);
                origins.add("http://" + loopback + ":" + VITE_PORT);
            }
        }
        List<String> givenOrigins = request.headers().getAll("Origin");
        return hasHost(request, publicHosts(request))
                && givenOrigins.size() <= 1
                && givenOrigins.stream().allMatch(origins::contains);
    }

    private List<String> publicHosts(HttpServerRequest request) {
        List<String> hosts = new ArrayList<>(hostsOf(settings.publicUrl()));
        if (isLocal()) {
            int port = request.localAddress().port();
            for (String loopback : LOOPBACK) {
                hosts.add(loopback + ":" + port);
            }
        }
        return hosts;
    }

    private boolean isLocal() {
        return settings.devUser() != null || LaunchMode.current() == LaunchMode.DEVELOPMENT;
    }

    private static boolean hasHost(HttpServerRequest request, List<String> hosts) {
        List<String> given = request.headers().getAll("Host");
        return given.size() == 1 && hosts.contains(given.getFirst().toLowerCase(Locale.ROOT));
    }

    private static List<String> hostsOf(URI url) {
        String authority = authority(url);
        return authority.equals(name(url)) ? List.of(authority, authority + ":" + standardPort(url)) : List.of(authority);
    }

    private static String authority(URI url) {
        return url.getPort() == -1 || url.getPort() == standardPort(url) ? name(url) : name(url) + ":" + url.getPort();
    }

    private static String scheme(URI url) {
        return url.getScheme().toLowerCase(Locale.ROOT);
    }

    private static String name(URI url) {
        return url.getHost().toLowerCase(Locale.ROOT);
    }

    private static int standardPort(URI url) {
        return scheme(url).equals("https") ? 443 : 80;
    }
}
