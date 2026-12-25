package com.snidel.store.fitcheck.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "fit_check_votes")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FitCheckVote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "room_id", nullable = false)
    private Long roomId;

    @Column(name = "product_slug", nullable = false, length = 220)
    private String productSlug;

    @Column(name = "voter_name", nullable = false, length = 60)
    private String voterName;

    @Column(name = "reaction", nullable = false, length = 20)
    private String reaction;

    @Column(name = "comment", length = 300)
    private String comment;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Builder
    public FitCheckVote(Long roomId, String productSlug, String voterName, String reaction, String comment) {
        this.roomId = roomId;
        this.productSlug = productSlug;
        this.voterName = voterName;
        this.reaction = reaction;
        this.comment = comment;
    }
}
