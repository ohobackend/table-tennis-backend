package com.tabletennis.app.domain.group.dto;

import jakarta.validation.constraints.*;

public final class GroupRequests {
    public record AutoAssign(
        @Positive @Max(1000) Integer groupCount,
        boolean seedByRanking,
        @Pattern(regexp = "RANDOM|SEED|MANUAL") String assignMode,
        Boolean spreadSameClub,
        Boolean keepFixedSeeds
    ) {}

    public record MoveParticipant(
        @NotNull @Positive Integer userId,
        @NotNull @Positive Integer fromGroupId,
        @NotNull @Positive Integer toGroupId,
        @Size(max = 500) String reason
    ) {}

    public record Create(@NotBlank @Size(max = 50) String groupName) {}
    public record Participant(@NotNull @Positive Integer userId, @Positive Integer groupRank) {}
    public record Rank(@Positive Integer groupRank) {}
}
