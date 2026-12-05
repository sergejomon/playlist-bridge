package org.hoohoot.bridge.adapter.out.persistence;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "playlist_session")
public class SessionRow extends PanacheEntityBase {

    @EmbeddedId
    public SessionKey key;

    @Column(insertable = false, updatable = false)
    public Long added;

    @JdbcTypeCode(SqlTypes.JSON)
    public String session;
}
