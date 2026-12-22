package com.tabletennis.app.domain.tournament.dto;

import com.tabletennis.app.common.util.Status;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

public record TournamentResponse(
    Integer tournamentYear,
    Integer tournamentId,
    String tournamentName,
    String location,
    Integer organizerId,
    LocalDate startDate,
    LocalDate endDate,
    BigDecimal entryFee,
    String eventInfo,
    String prizeInfo,
    String notes,
    Integer capacity,
    LocalDate registrationStart,
    LocalDate registrationEnd,
    String isClosed,
    String isFinalized,
    OffsetDateTime finalizedAt,
    Integer courtCount,
    Boolean allowPublicResults,
    String defaultCompetitionType,
    Status status,
    Long currentParticipants,
    Long totalMatches,
    Long completedMatches
) {}
