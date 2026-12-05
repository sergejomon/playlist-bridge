package org.hoohoot.bridge.application;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executor;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

@ApplicationScoped
public class Accounts {

    private final Connections connections;
    private final Lock lidarrWrites = new ReentrantLock();
    private final ArtistAdds artistAdds = new ArtistAdds();
    private final Executor runner = task -> Thread.ofVirtual().start(task);
    private final ConcurrentMap<String, Account> accounts = new ConcurrentHashMap<>();

    @Inject
    public Accounts(Connections connections) {
        this.connections = connections;
    }

    public Account of(User user) {
        return accounts.computeIfAbsent(user.uid(), uid -> new Account(uid, connections, lidarrWrites, artistAdds, runner));
    }
}
