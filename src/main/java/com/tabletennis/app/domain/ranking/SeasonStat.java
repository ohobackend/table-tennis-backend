package com.tabletennis.app.domain.ranking;
import jakarta.persistence.*;
import lombok.*;
import java.time.OffsetDateTime;
@Entity @Table(name="season_stat") @Getter @Setter
public class SeasonStat {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Integer statId;
    @Column(nullable=false) private Integer userId;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=10) private PeriodType periodType;
    @Column(nullable=false,length=10) private String periodKey;
    @Column(nullable=false) private Integer matchCount;
    @Column(nullable=false) private Integer winCount;
    @Column(nullable=false) private Double winRate;
    @Column(nullable=false) private Double avgScore;
    @Column(nullable=false) private OffsetDateTime calculatedAt;
}
