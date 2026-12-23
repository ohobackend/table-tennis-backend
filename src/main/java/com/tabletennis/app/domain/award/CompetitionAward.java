package com.tabletennis.app.domain.award;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.OffsetDateTime;

@Entity
@Table(name = "competition_award")
@Getter @Setter
public class CompetitionAward {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "award_id")
    private Long awardId;

    @Column(name = "competition_id", nullable = false)
    private Integer competitionId;

    @Column(name = "place", nullable = false)
    private Integer place;

    @Column(name = "entry_id", nullable = false)
    private Long entryId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;
}
