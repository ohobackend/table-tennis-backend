package com.tabletennis.app.domain.tournament.dto;

import com.tabletennis.app.common.util.Status;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;

public record TournamentRequest(
    @NotNull @Min(1900) @Max(9999) Integer tournamentYear,
    @NotBlank @Size(max = 100) String tournamentName,
    @Size(max = 50) String region,
    @Size(max = 50) String hostName,
    @Size(max = 100) String location,
    @Positive Integer organizerId,
    @NotNull LocalDate startDate,
    @NotNull LocalDate endDate,
    @DecimalMin("0") BigDecimal entryFee,
    @Size(max = 500) String eventInfo,
    @Size(max = 500) String prizeInfo,
    @Size(max = 500) String notes,
    @Positive Integer capacity,
    LocalDate registrationStart,
    LocalDate registrationEnd,
    @Pattern(regexp = "[YN]") String isClosed,
    @Min(1) Integer courtCount,
    Boolean allowPublicResults,
    @Pattern(regexp = "ROUND_ROBIN|GROUP_STAGE|SINGLE_ELIMINATION|DOUBLE_ELIMINATION") String defaultCompetitionType,
    Status status
) {}
