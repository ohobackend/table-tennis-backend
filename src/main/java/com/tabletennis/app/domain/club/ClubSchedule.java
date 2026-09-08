package com.tabletennis.app.domain.club;
import jakarta.persistence.*;
import lombok.*;
import java.time.*;
@Entity @Table(name="club_schedule") @Getter @Setter
public class ClubSchedule {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Integer scheduleId;
 @Column(nullable=false) private Integer teamId;
 @Column(nullable=false,length=100) private String title;
 @Column(nullable=false) private LocalDate scheduleDate;
 @Column(nullable=false) private LocalTime startTime;
 @Column(length=100) private String location;
 @Column(nullable=false) private Integer createdBy;
 @Column(nullable=false) private LocalDate createdAt;
}
