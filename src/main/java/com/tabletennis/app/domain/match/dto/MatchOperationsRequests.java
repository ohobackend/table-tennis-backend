package com.tabletennis.app.domain.match.dto;

import com.tabletennis.app.common.util.Status;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;

public final class MatchOperationsRequests {
    public record OrderRequest(
        @NotEmpty List<@NotNull @Positive Long> matchIds
    ) {}

    public record AutoScheduleRequest(
        @NotNull OffsetDateTime startTime,
        @NotNull @Min(1) @Max(240) Integer avgMinutes,
        @Positive Integer courtCount,
        @Min(0) @Max(240) Integer minRestMinutes,
        Boolean autoReferee
    ) {}

    public record ScheduleItem(
        @NotNull @Positive Integer matchId,
        OffsetDateTime scheduledAt,
        @Positive Integer courtNumber,
        @Size(max = 50) String refereeName
    ) {}

    public record BatchScheduleRequest(
        @NotEmpty List<@NotNull @Valid ScheduleItem> items
    ) {}

    public record StatusChangeRequest(
        @NotNull Status status,
        @Size(max = 500) String reason
    ) {}
}
