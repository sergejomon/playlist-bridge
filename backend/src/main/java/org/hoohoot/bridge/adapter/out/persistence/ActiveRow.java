package org.hoohoot.bridge.adapter.out.persistence;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "active_playlist")
public class ActiveRow extends PanacheEntityBase {

    @Id
    public String uid;

    @Column(name = "spotify_playlist_id")
    public String spotifyPlaylistId;
}
