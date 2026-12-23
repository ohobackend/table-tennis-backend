package com.tabletennis.app.domain.backup.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record TournamentRestoreResponse(
    String schemaVersion,
    String mode,
    int tournamentYear,
    int tournamentId,
    String tournamentName,
    int restoredMembers,
    int restoredCompetitions,
    int restoredGroups,
    int restoredEntries,
    int restoredMatches,
    int restoredSets,
    int restoredAwards
) {}
