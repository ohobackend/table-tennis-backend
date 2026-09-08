package com.tabletennis.app.domain.team;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;
@Entity @Table(name="tournament_team_registration") @Getter @Setter
public class TournamentTeamRegistration {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Integer registrationId;
 private Integer tournamentYear;
 private Integer tournamentId;
 private Integer teamId;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private RegistrationStatus status;
 private LocalDate appliedAt;
 private LocalDate reviewedAt;
 @Column(length=500) private String notes;
}
