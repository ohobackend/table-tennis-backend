package com.tabletennis.app.domain.team;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;

@Entity @Table(name="team_join_request") @Getter @Setter
public class TeamJoinRequest {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Integer requestId;
    @Column(nullable=false) private Integer teamId;
    @Column(nullable=false) private Integer userId;
    @Column(length=200) private String message;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private RegistrationStatus status;
    @Column(nullable=false) private LocalDate requestedAt;
    private LocalDate reviewedAt;
}
