package com.tabletennis.app.domain.backup.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tabletennis.app.common.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record TournamentBackupPayload(
    @NotBlank String schemaVersion,
    OffsetDateTime exportedAt,
    @NotNull @Valid TournamentSnapshot tournament,
    RuleSnapshot rule,
    List<MemberSnapshot> members,
    List<CompetitionSnapshot> competitions,
    List<GroupSnapshot> groups,
    List<EntrySnapshot> entries,
    List<MatchSnapshot> matches,
    List<AwardSnapshot> awards
) {
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record TournamentSnapshot(
        @NotNull Integer tournamentYear,
        Integer tournamentId,
        @NotBlank String tournamentName,
        String region,
        String hostName,
        String location,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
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
        Status status
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record RuleSnapshot(
        int bestOf,
        int targetScore,
        boolean deuceEnabled,
        int timeoutCount,
        int winPoints,
        int lossPoints,
        int walkoverLossPoints,
        int forfeitLossPoints,
        String tieBreakOrder,
        boolean includeWalkoverInStats
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record MemberSnapshot(
        Long memberId,
        String name,
        String gender,
        String division,
        String openDivision,
        String clubName,
        Integer birthYear,
        boolean isLocal,
        boolean isHopeEligible,
        String notes
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record CompetitionSnapshot(
        Integer competitionId,
        String competitionName,
        Integer criteriaId,
        String eventType,
        CompetitionType competitionType,
        MatchFormat matchFormat,
        Integer competitionOrder,
        String hasGroups,
        Integer playersPerGroup,
        String description,
        Status status,
        String drawFormat,
        Integer drawGroupCount,
        Integer drawQualifyPerGroup,
        Integer drawBestOf,
        Integer drawTableCount,
        Boolean drawSpreadSameClub,
        Boolean drawPlayAllSets,
        boolean awardsConfirmed,
        Boolean awardsManuallyManaged
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record GroupSnapshot(
        Integer groupId,
        Integer competitionId,
        String groupName,
        String isFinalized,
        OffsetDateTime finalizedAt,
        String tieBreakNote
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record EntrySnapshot(
        Long entryId,
        Integer competitionId,
        Integer entryNo,
        String entryKind,
        String teamGenerationType,
        String autoBatchId,
        Integer teamNo,
        List<Long> memberIds,
        String eligibilityStatus,
        String eligibilityMessage,
        boolean attended,
        Integer seedNumber,
        String notes,
        Integer groupId,
        Integer groupOrder,
        Integer groupRank
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record MatchSnapshot(
        Integer matchId,
        Integer competitionId,
        Integer groupId,
        String matchCode,
        String stage,
        String roundLabel,
        Integer rotation,
        Integer bestOf,
        Integer matchRound,
        Integer matchNumber,
        Integer matchOrder,
        Integer courtNumber,
        Status status,
        WinnerSide winnerSide,
        Integer sideASets,
        Integer sideBSets,
        Integer totalSets,
        Long sideAEntryId,
        Long sideBEntryId,
        Integer nextMatchId,
        Side nextMatchSlot,
        String isBye,
        String walkoverReason,
        String notes,
        OffsetDateTime scheduledAt,
        String location,
        String refereeName,
        OffsetDateTime calledAt,
        OffsetDateTime startedAt,
        OffsetDateTime endedAt,
        OffsetDateTime completedAt,
        List<SetSnapshot> sets
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record SetSnapshot(
        int setNumber,
        int sideAPoint,
        int sideBPoint
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record AwardSnapshot(
        Integer competitionId,
        int place,
        Long entryId
    ) {}
}
