package com.tabletennis.app.domain.tournament.dto;

import java.util.List;

public record TournamentRuleResponse(
    Integer tournamentYear,
    Integer tournamentId,
    Integer bestOf,
    Integer targetScore,
    Boolean deuceEnabled,
    Integer timeoutCount,
    Integer winPoints,
    Integer lossPoints,
    Integer walkoverLossPoints,
    Integer forfeitLossPoints,
    List<String> tieBreakOrder,
    Boolean includeWalkoverInStats
) {}
