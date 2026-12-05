package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertFalse;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.Map;
import org.junit.jupiter.api.Test;

@QuarkusTest
@TestProfile(UnsetApiAddressTest.NoApiAddress.class)
class UnsetApiAddressTest extends RouteTest {

    public static class NoApiAddress implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("bridge.api-url", "");
        }
    }

    @Test
    void leavesTheApiAddressOutWhenItIsNotSet() {
        assertFalse(expect(200, api.get("/api/status")).body().has("apiUrl"));
    }
}
