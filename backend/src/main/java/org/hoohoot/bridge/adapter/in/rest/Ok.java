package org.hoohoot.bridge.adapter.in.rest;

public record Ok(boolean ok) {

    static final Ok DONE = new Ok(true);
}
