package com.tabletennis.app.domain.team;
import jakarta.persistence.*;
import lombok.*;
import java.io.Serializable;
@Embeddable @Data @NoArgsConstructor @AllArgsConstructor
public class TeamMemberId implements Serializable {
 private Integer teamId;
 private Integer userId;
}
