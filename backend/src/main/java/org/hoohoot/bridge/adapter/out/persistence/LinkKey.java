package org.hoohoot.bridge.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record LinkKey(
        @Column(name = "uid") String uid,
        @Column(name = "position") int position) {
}
