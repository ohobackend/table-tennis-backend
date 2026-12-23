package com.tabletennis.app.domain.match.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Max;
import java.util.List;

public record MatchResultRequest(
    @NotNull(message = "sideASets는 필수입니다.")
    @Min(value = 0, message = "sideASets는 0 이상이어야 합니다.")
    Integer sideASets,

    @NotNull(message = "sideBSets는 필수입니다.")
    @Min(value = 0, message = "sideBSets는 0 이상이어야 합니다.")
    Integer sideBSets,

    List<@NotNull @Valid SetPointItem> sets
) {
    public record SetPointItem(
        @NotNull @Min(1) @Max(7) Integer setNumber,
        @NotNull @Min(0) Integer sideAPoint,
        @NotNull @Min(0) Integer sideBPoint
    ) {}
}
