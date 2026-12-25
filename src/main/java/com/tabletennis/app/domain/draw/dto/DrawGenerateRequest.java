package com.tabletennis.app.domain.draw.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.util.List;

public record DrawGenerateRequest(
    @Pattern(
        regexp = "GROUP_THEN_KNOCKOUT|GROUP_ONLY|ROUND_ROBIN|KNOCKOUT_ONLY|SINGLE_ELIMINATION",
        message = "유효하지 않은 대진 방식(format)입니다."
    )
    String format,

    @Min(value = 1, message = "groupCount는 1 이상이어야 합니다.")
    @Max(value = 256, message = "groupCount는 256 이하여야 합니다.")
    Integer groupCount,

    @Min(value = 1, message = "qualifyPerGroup은 1 이상이어야 합니다.")
    @Max(value = 64, message = "qualifyPerGroup은 64 이하여야 합니다.")
    Integer qualifyPerGroup,

    @Min(value = 3, message = "bestOf는 3, 5, 7, 8, 9 중 하나여야 합니다.")
    @Max(value = 9, message = "bestOf는 3, 5, 7, 8, 9 중 하나여야 합니다.")
    @Schema(allowableValues = {"3", "5", "7", "8", "9"})
    Integer bestOf,

    @Min(value = 1, message = "tableCount는 1 이상이어야 합니다.")
    @Max(value = 128, message = "tableCount는 128 이하여야 합니다.")
    Integer tableCount,

    Boolean spreadSameClub,
    @Schema(defaultValue = "false", description = "과반 승리 후에도 모든 세트 진행")
    Boolean playAllSets,
    Boolean regenerate,
    Boolean force,
    List<@NotEmpty(message = "수동 편성 팀에는 최소 1명 이상이 포함되어야 합니다.") List<@NotNull @Positive Long>> manualTeams
) {}
