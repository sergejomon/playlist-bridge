package org.hoohoot.bridge.domain;

import java.util.List;

@FunctionalInterface
public interface SongSearch {
    List<NavidromeSong> search(String query, int songCount);
}
