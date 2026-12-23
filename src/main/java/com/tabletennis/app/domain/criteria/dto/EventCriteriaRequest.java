package com.tabletennis.app.domain.criteria.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EventCriteriaRequest(
    @NotBlank(message = "경기 유형(category)은 필수입니다.")
    @Pattern(regexp = "^(SINGLES|DOUBLES|MIXED_DOUBLES|TEAM)$", message = "category는 SINGLES, DOUBLES, MIXED_DOUBLES, TEAM 중 하나여야 합니다.")
    String category,

    @NotBlank(message = "종목 기준명(name)은 필수입니다.")
    @Size(min = 1, max = 100, message = "종목 기준명(name)은 1~100자여야 합니다.")
    String name,

    @Pattern(regexp = "^(M|F|MIXED|ANY)$", message = "gender는 M, F, MIXED, ANY 중 하나여야 합니다.")
    String gender,

    @NotBlank(message = "지역 구분(regionScope)은 필수입니다.")
    @Pattern(regexp = "^(OPEN|LOCAL)$", message = "regionScope는 OPEN 또는 LOCAL이어야 합니다.")
    String regionScope,

    @NotBlank(message = "부수 범위(divisionRange)는 필수입니다.")
    @Size(min = 1, max = 100, message = "부수 범위(divisionRange)는 1~100자여야 합니다.")
    String divisionRange,

    Integer handicapSumMin,

    Integer handicapSumMax,

    @Min(value = 0, message = "maxHandicap은 0 이상이어야 합니다.")
    Integer maxHandicap,

    @Size(max = 500, message = "설명(description)은 최대 500자입니다.")
    String description,

    @Min(value = 1, message = "displayOrder는 1 이상이어야 합니다.")
    Integer displayOrder
) {
    public String resolvedGender() {
        return gender != null ? gender : "ANY";
    }
}
