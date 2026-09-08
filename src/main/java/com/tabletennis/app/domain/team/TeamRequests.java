package com.tabletennis.app.domain.team;
import jakarta.validation.constraints.*;
import java.util.List;
public class TeamRequests {
 public record Save(@NotBlank @Size(max=50) String teamName,@NotNull TeamType teamType,
                    String logoImage,@Size(max=500) String description) {}
 public record Member(@NotNull @Positive Integer userId) {}
 public record Captain(@NotNull @Positive Integer newCaptainUserId) {}
 public record Apply(@NotNull @Positive Integer teamId,
                     @NotEmpty List<@NotNull @Positive Integer> rosterUserIds,@Size(max=500) String notes) {}
 public record Review(@NotNull RegistrationStatus status,@Size(max=500) String notes) {}
}
