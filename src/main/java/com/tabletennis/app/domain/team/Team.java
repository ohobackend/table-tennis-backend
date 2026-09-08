package com.tabletennis.app.domain.team;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;
@Entity @Table(name="team") @Getter @Setter
public class Team {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Integer teamId;
 @Column(nullable=false,length=50) private String teamName;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private TeamType teamType;
 @Column(nullable=false) private Integer captainId;
 @Column(columnDefinition="text") private String logoImage;
 @Column(length=500) private String description;
 private LocalDate createdAt;
}
