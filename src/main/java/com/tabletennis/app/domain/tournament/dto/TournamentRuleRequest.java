package com.tabletennis.app.domain.tournament.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public record TournamentRuleRequest(
    @NotNull Integer bestOf,
    @Min(1) @Max(100) Integer targetScore,
    Boolean deuceEnabled,
    @Min(0) @Max(2) Integer timeoutCount,
    @Min(0) Integer winPoints,
    @Min(0) Integer lossPoints,
    @Min(0) Integer walkoverLossPoints,
    @Min(0) Integer forfeitLossPoints,
    List<@NotBlank String> tieBreakOrder,
    Boolean includeWalkoverInStats
) {}
