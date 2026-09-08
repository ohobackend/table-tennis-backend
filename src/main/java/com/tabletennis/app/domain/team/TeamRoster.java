package com.tabletennis.app.domain.team;
import jakarta.persistence.*;
import lombok.*;
@Entity @Table(name="team_roster") @Getter @Setter
public class TeamRoster {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Integer rosterId;
 private Integer registrationId;
 private Integer userId;
 @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR)
 @Column(columnDefinition="char(1)",nullable=false) private String isCaptain;
}
