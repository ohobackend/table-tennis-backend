package com.tabletennis.app.domain.standings.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record StandingsResponse(
    List<GroupStanding> groups
) {
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record GroupStanding(
        int groupId,
        String groupName,
        boolean finalized,
        boolean tieUnresolved,
        List<StandingRow> rows
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record StandingRow(
        int rank,
        Long entryId,
        String displayName,
        int played,
        int wins,
        int draws,
        int losses,
        int setsWon,
        int setsLost,
        Double setRatio,
        String setRatioDisplay,
        String status
    ) {}
}
