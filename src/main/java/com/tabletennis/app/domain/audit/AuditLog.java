package com.tabletennis.app.domain.audit;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.OffsetDateTime;

@Entity
@Table(name = "audit_log")
@Getter @Setter
public class AuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "tournament_year", nullable = false)
    private Integer tournamentYear;

    @Column(name = "tournament_id", nullable = false)
    private Integer tournamentId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "actor_name", length = 100, nullable = false)
    private String actorName;

    @Column(name = "action", length = 100, nullable = false)
    private String action;

    @Column(name = "target", length = 200, nullable = false)
    private String target;

    @Column(name = "before_value", columnDefinition = "text")
    private String beforeValue;

    @Column(name = "after_value", columnDefinition = "text")
    private String afterValue;

    @Column(name = "reason", length = 500)
    private String reason;
}
