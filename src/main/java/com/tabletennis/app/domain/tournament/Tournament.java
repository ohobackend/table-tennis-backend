package com.tabletennis.app.domain.tournament;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.*;
import java.math.BigDecimal;
import com.tabletennis.app.common.util.*;

@Entity
@Table(name = "\"tournament\"")
@Getter @Setter
public class Tournament {
    @Column(nullable=false,columnDefinition="char(1)") @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR) private String isFinalized="N";
    private OffsetDateTime finalizedAt;
    private Integer capacity;
    private LocalDate registrationStart;
    private LocalDate registrationEnd;
    @Column(columnDefinition="char(1)", nullable=false)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR)
    private String isClosed = "N";
    @EmbeddedId
    private TournamentId id;
    @Column(name = "tournament_name", length = 100, nullable = false)
    private String tournamentName;
    @Column(name = "region", length = 50)
    private String region;
    @Column(name = "host_name", length = 50)
    private String hostName;
    @Column(name = "location", length = 100)
    private String location;
    @Column(name = "organizer_id")
    private Integer organizerId;
    @Column(name = "start_date")
    private LocalDate startDate;
    @Column(name = "end_date")
    private LocalDate endDate;
    @Column(name = "entry_fee")
    private BigDecimal entryFee;
    @Column(name = "event_info", length = 500)
    private String eventInfo;
    @Column(name = "prize_info", length = 500)
    private String prizeInfo;
    @Column(name = "notes", length = 500)
    private String notes;
    @Column(name = "court_count", nullable = false)
    private Integer courtCount = 8;
    @Column(name = "allow_public_results", nullable = false)
    private Boolean allowPublicResults = true;
    @Column(name = "default_competition_type", length = 50, nullable = false)
    private String defaultCompetitionType = "GROUP_STAGE";
    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20, nullable = false)
    private Status status = Status.SCHEDULED;
    @com.fasterxml.jackson.annotation.JsonIgnore
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="organizer_id", referencedColumnName="user_id", insertable=false, updatable=false)
    private com.tabletennis.app.domain.user.User organizer;
}
