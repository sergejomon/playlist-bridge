package org.hoohoot.bridge.application;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import org.hoohoot.bridge.domain.SpotifyClient;
import org.hoohoot.bridge.domain.SpotifyLogin;

public final class Account {

    public record Current(BridgeService bridge, SpotifyClient spotify, boolean demo) {
    }

    private final String uid;
    private final Connections connections;
    private final Lock lidarrWrites;
    private final ArtistAdds artistAdds;
    private final Executor runner;
    private final SpotifyClient spotify;
    private final SpotifyLogin login;
    private BridgeService live;
    private String liveUsername;
    private Current demo;

    Account(String uid, Connections connections, Lock lidarrWrites, ArtistAdds artistAdds, Executor runner) {
        this.uid = uid;
        this.connections = connections;
        this.lidarrWrites = lidarrWrites;
        this.artistAdds = artistAdds;
        this.runner = runner;
        this.spotify = connections.spotify();
        this.login = new SpotifyLogin(connections.publicUrl());
    }

    public synchronized Current current(String username) {
        return demo != null ? demo : new Current(live(username), spotify, false);
    }

    public synchronized SpotifyLogin.Start beginLogin(boolean forApp) {
        return login.begin(demo != null ? demo.spotify() : spotify, forApp);
    }

    public SpotifyLogin.Outcome completeLogin(String nonce, Map<String, List<String>> query) {
        return login.complete(nonce, query);
    }

    public boolean demoAvailable() {
        return connections.demoAvailable();
    }

    public synchronized void enterDemo(String username) {
        if (!demoAvailable()) {
            throw new BridgeException("Demo mode is only available in local development", 409);
        }
        if (current(username).bridge().isRunning()) {
            throw new BridgeException(
                    "Albums are being requested or a playlist is being synced. Connect again when that has finished.",
                    409);
        }
        demo = newDemo();
        login.clear();
    }

    public synchronized void leaveDemo() {
        if (demo == null) {
            throw new BridgeException("There is no real connection to go back to.", 409);
        }
        if (demo.bridge().isRunning()) {
            throw new BridgeException("The demo is still working. Try again when it has finished.", 409);
        }
        demo = null;
        login.clear();
    }

    private BridgeService live(String username) {
        if (live != null && !username.equals(liveUsername) && live.retire()) {
            live = null;
        }
        if (live == null) {
            live = new BridgeService(spotify, connections.navidrome(username), connections.lidarr(),
                    connections.musicbrainz(), connections.store(uid), lidarrWrites, RunClock.system(), runner,
                    connections.lidarrSelection()::narrow, artistAdds);
            liveUsername = username;
        }
        return live;
    }

    private Current newDemo() {
        Connections.Demo services = connections.demo();
        BridgeService bridge = new BridgeService(services.spotify(), services.navidrome(), services.lidarr(),
                services.musicbrainz(), services.store(), new ReentrantLock(), services.clock(), runner);
        return new Current(bridge, services.spotify(), true);
    }
}
