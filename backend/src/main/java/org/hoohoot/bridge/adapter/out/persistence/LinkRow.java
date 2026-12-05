package org.hoohoot.bridge.adapter.out.persistence;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "playlist_link")
public class LinkRow extends PanacheEntityBase {

    @EmbeddedId
    public LinkKey key;

    @JdbcTypeCode(SqlTypes.JSON)
    public String link;
}
