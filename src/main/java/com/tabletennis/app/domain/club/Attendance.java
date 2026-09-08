package com.tabletennis.app.domain.club;
import jakarta.persistence.*;
import lombok.*;
import java.time.OffsetDateTime;
@Entity @Table(name="attendance") @Getter @Setter
public class Attendance {
 @EmbeddedId private AttendanceId id;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=10) private AttendanceStatus status;
 @Column(nullable=false) private OffsetDateTime respondedAt;
}
