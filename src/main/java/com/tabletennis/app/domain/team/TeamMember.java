package com.tabletennis.app.domain.team;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;
@Entity @Table(name="team_member") @Getter @Setter
public class TeamMember {
 @EmbeddedId private TeamMemberId id;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private TeamRole role;
 private LocalDate joinedAt;
}
