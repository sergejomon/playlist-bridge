package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
@TestProfile(DevelopmentSecurityTest.LocalUser.class)
class DevelopmentSecurityTest extends RouteTest {

    public static class LocalUser implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("bridge.dev-user", "local", "quarkus.http.host", "127.0.0.1");
        }
    }

    private Api local(String host) {
        return Api.anonymous(base).with("Host", host);
    }

    @Test
    void givesALoopbackRequestTheLocalIdentity() {
        Api.Reply reply = expect(200, local("localhost:" + base.getPort()).get("/api/status"));

        assertEquals("local", reply.body().path("username").asText());
    }

    @Test
    void acceptsTheLoopbackHostsWithTheServerPort() {
        for (String host : List.of("127.0.0.1:" + base.getPort(), "localhost:" + base.getPort(), "bridge.test")) {
            expect(200, local(host).get("/api/status"));
        }
    }

    @Test
    void refusesOtherLoopbackHosts() {
        int port = base.getPort();
        for (String host : List.of("127.0.0.1:" + (port + 1), "localhost:" + (port + 1), "127.0.0.1", "localhost",
                "127.0.0.2:" + port, "[::1]:" + port, "evil.example:" + port)) {
            expect(403, local(host).get("/api/status"));
        }
    }

    @Test
    void acceptsTheLoopbackAndViteOrigins() {
        int port = base.getPort();
        for (String origin : List.of("http://127.0.0.1:" + port, "http://localhost:" + port,
                "http://localhost:5173", "http://127.0.0.1:5173")) {
            expect(200, local("localhost:" + port).with("Origin", origin).get("/api/status"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://evil.example:5173", "https://localhost:5173", "null"})
    void stillRefusesOtherOrigins(String origin) {
        expect(403, local("localhost:" + base.getPort()).with("Origin", origin).get("/api/status"));
    }
}
