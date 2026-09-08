package com.tabletennis.app.domain.club;
import jakarta.persistence.*;
import lombok.*;
import java.io.Serializable;
@Embeddable @Data @NoArgsConstructor @AllArgsConstructor
public class AttendanceId implements Serializable {
 private Integer scheduleId;
 private Integer userId;
}
