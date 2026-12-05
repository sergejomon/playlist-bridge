package org.hoohoot.bridge.domain;

final class Text {

    private Text() {
    }

    static boolean present(String value) {
        return value != null && !value.isEmpty();
    }
}
