package org.hoohoot.bridge.domain;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

final class Memo<K, V> implements Function<K, V> {

    private final Function<K, V> load;
    private final Map<K, Supplier<V>> known = new HashMap<>();

    Memo(Function<K, V> load) {
        this.load = load;
    }

    @Override
    public V apply(K key) {
        return known.computeIfAbsent(key, this::attempt).get();
    }

    private Supplier<V> attempt(K key) {
        try {
            V value = load.apply(key);
            return () -> value;
        } catch (RuntimeException e) {
            return () -> {
                throw e;
            };
        }
    }
}
