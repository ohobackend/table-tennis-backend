package com.tabletennis.app.domain.competition;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.*;
import java.math.BigDecimal;
import com.tabletennis.app.common.util.*;

@Entity
@Table(name = "\"competition\"")
@Getter @Setter
public class Competition {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "competition_id")
    private Integer competitionId;
    @Column(name = "tournament_year")
    private Integer tournamentYear;
    @Column(name = "tournament_id")
    private Integer tournamentId;
    @Column(name = "competition_name", length = 100)
    private String competitionName;
    @Column(name = "criteria_id")
    private Integer criteriaId;
    @Column(name = "event_type", length = 30)
    private String eventType;
    @Enumerated(EnumType.STRING)
    @Column(name = "competition_type", length = 50)
    private CompetitionType competitionType;
    @Enumerated(EnumType.STRING)
    @Column(name = "match_format", length = 50)
    private MatchFormat matchFormat;
    @Column(name = "competition_order")
    private Integer competitionOrder;
    @Column(name = "has_groups", length = 1)
    private String hasGroups;
    @Column(name = "players_per_group")
    private Integer playersPerGroup;
    @Column(name = "description", length = 500)
    private String description;
    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20)
    private Status status;
    @Column(name = "draw_format", length = 30)
    private String drawFormat;
    @Column(name = "draw_group_count")
    private Integer drawGroupCount;
    @Column(name = "draw_qualify_per_group")
    private Integer drawQualifyPerGroup;
    @Column(name = "draw_best_of")
    private Integer drawBestOf;
    @Column(name = "draw_table_count")
    private Integer drawTableCount;
    @Column(name = "draw_spread_same_club")
    private Boolean drawSpreadSameClub;
    @Column(name = "draw_play_all_sets", nullable = false)
    private Boolean drawPlayAllSets = false;
    @Column(name = "awards_confirmed", nullable = false)
    private Boolean awardsConfirmed = false;
    @Column(name = "awards_manually_managed", nullable = false)
    private Boolean awardsManuallyManaged = false;
    @com.fasterxml.jackson.annotation.JsonIgnore
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumns({@JoinColumn(name="tournament_year", referencedColumnName="tournament_year", insertable=false, updatable=false), @JoinColumn(name="tournament_id", referencedColumnName="tournament_id", insertable=false, updatable=false)})
    private com.tabletennis.app.domain.tournament.Tournament tournament;
}
