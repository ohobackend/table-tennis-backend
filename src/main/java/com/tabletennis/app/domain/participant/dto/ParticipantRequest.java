package com.tabletennis.app.domain.participant.dto;

import jakarta.validation.constraints.*;

public record ParticipantRequest(
    @NotNull @Positive Integer userId,
    @Positive Integer finalRank,
    @Size(max = 500) String notes,
    @Size(max = 50) String division,
    Boolean isSeed,
    @Positive Integer seedNumber,
    @Pattern(regexp = "ACTIVE|CANCELLED") String status
) {}
