package com.tabletennis.app.domain.club;
import jakarta.validation.constraints.*;
import java.time.*;
public class ClubRequests {
 public record Schedule(@NotBlank @Size(max=100) String title,@NotNull LocalDate scheduleDate,
                        @NotNull LocalTime startTime,@Size(max=100) String location) {}
 public record Response(@NotNull AttendanceStatus status) {}
}
