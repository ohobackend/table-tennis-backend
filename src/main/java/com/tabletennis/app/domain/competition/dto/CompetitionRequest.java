package com.tabletennis.app.domain.competition.dto;
import jakarta.validation.constraints.*;
import com.tabletennis.app.common.util.*;
public record CompetitionRequest(
    @Positive Integer criteriaId,
    @Size(max=100) String competitionName,
    @Pattern(regexp="SINGLES|DOUBLES|MIXED_DOUBLES|TEAM") String eventType,
    CompetitionType competitionType,
    MatchFormat matchFormat,
    @Positive Integer competitionOrder,
    @Pattern(regexp="Y|N") String hasGroups,
    @Positive Integer playersPerGroup,
    @Size(max=300) String description,
    Status status
) {}
