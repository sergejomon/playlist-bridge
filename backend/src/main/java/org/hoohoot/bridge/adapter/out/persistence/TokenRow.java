package org.hoohoot.bridge.adapter.out.persistence;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "api_token")
public class TokenRow extends PanacheEntityBase {

    @Id
    public String id;

    public String uid;

    public String username;

    public String name;

    public String hash;

    public Instant created;

    @Column(name = "last_used")
    public Instant lastUsed;
}
