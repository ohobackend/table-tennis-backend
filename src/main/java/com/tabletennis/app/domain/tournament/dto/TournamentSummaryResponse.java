package com.tabletennis.app.domain.tournament.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tabletennis.app.common.util.Status;
import java.time.LocalDate;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record TournamentSummaryResponse(
    int tournamentYear,
    int tournamentId,
    String tournamentName,
    LocalDate startDate,
    String region,
    String hostName,
    String location,
    long memberCount,
    long entryCount,
    int competitionCount,
    long totalMatches,
    long completedMatches,
    double progressRate,
    List<CompetitionSummaryItem> competitions,
    PipelineSummary pipeline
) {
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record CompetitionSummaryItem(
        int competitionId,
        String competitionName,
        String eventType,
        long entryCount,
        long totalMatches,
        long completedMatches,
        double progressRate,
        Status status
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PipelineSummary(
        long memberRegistered,
        long entriesRegistered,
        int drawsGenerated,
        long resultsCompleted
    ) {}
}
