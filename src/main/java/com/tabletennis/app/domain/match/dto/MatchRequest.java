package com.tabletennis.app.domain.match.dto;

import com.tabletennis.app.common.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;

public record MatchRequest(
    @NotNull @Positive Integer competitionId,
    @Positive Integer groupId,
    @NotNull @Min(0) Integer matchRound,
    @Positive Integer matchNumber,
    @Positive Integer courtNumber,
    @Positive Integer nextMatchId,
    Side nextMatchSlot,
    @Size(max = 500) String notes,
    OffsetDateTime scheduledAt,
    @Size(max = 100) String location,
    @NotEmpty @Size(max = 100) List<@NotNull @Valid Participant> participants,
    @Positive Integer matchOrder,
    @Size(max = 50) String refereeName,
    OffsetDateTime calledAt,
    OffsetDateTime startedAt,
    OffsetDateTime endedAt,
    Long version
) {
    public record Participant(
        @NotNull @Positive Integer userId,
        @NotNull Side side,
        @NotNull @Positive Integer participantOrder
    ) {}
}
