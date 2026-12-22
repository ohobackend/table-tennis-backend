package com.tabletennis.app.domain.tournament;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "tournament_rule")
@Getter @Setter
public class TournamentRule {
    @EmbeddedId
    private TournamentId id;

    @Column(name = "best_of", nullable = false)
    private Integer bestOf = 5;

    @Column(name = "target_score", nullable = false)
    private Integer targetScore = 11;

    @Column(name = "deuce_enabled", nullable = false)
    private Boolean deuceEnabled = true;

    @Column(name = "timeout_count", nullable = false)
    private Integer timeoutCount = 1;

    @Column(name = "win_points", nullable = false)
    private Integer winPoints = 2;

    @Column(name = "loss_points", nullable = false)
    private Integer lossPoints = 1;

    @Column(name = "walkover_loss_points", nullable = false)
    private Integer walkoverLossPoints = 0;

    @Column(name = "forfeit_loss_points", nullable = false)
    private Integer forfeitLossPoints = 0;

    @Column(name = "tie_break_order", length = 500, nullable = false)
    private String tieBreakOrder = "HEAD_TO_HEAD,SET_DIFF,POINT_DIFF,ADMIN";

    @Column(name = "include_walkover_in_stats", nullable = false)
    private Boolean includeWalkoverInStats = false;
}
