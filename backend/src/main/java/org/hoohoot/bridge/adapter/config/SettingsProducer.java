package org.hoohoot.bridge.adapter.config;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;

@ApplicationScoped
public class SettingsProducer {

    @Produces
    @Singleton
    BridgeSettings settings() {
        Config config = ConfigProvider.getConfig();
        return BridgeSettings.read(
                name -> config.getOptionalValue(name, String.class),
                config.getOptionalValue("quarkus.http.host", String.class).orElse(null));
    }

    void verifyAtStartup(@Observes StartupEvent event, BridgeSettings settings) {
        settings.publicUrl();
    }
}
