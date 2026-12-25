package com.tabletennis.app.domain.match.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record MatchResultRequest(
    @Min(value = 0, message = "sideASets는 0 이상이어야 합니다.")
    Integer sideASets,

    @Min(value = 0, message = "sideBSets는 0 이상이어야 합니다.")
    Integer sideBSets,

    @Size(min = 0, max = 9, message = "세트는 최대 9개까지 입력할 수 있습니다.")
    List<@NotNull @Valid SetPointItem> sets
) {
    public MatchResultRequest {
        if ((sideASets == null || sideBSets == null) && sets != null && !sets.isEmpty()) {
            int a = 0;
            int b = 0;
            for (SetPointItem item : sets) {
                if (item != null && item.sideAPoint() != null && item.sideBPoint() != null) {
                    if (item.sideAPoint() > item.sideBPoint()) a++;
                    else if (item.sideBPoint() > item.sideAPoint()) b++;
                }
            }
            if (sideASets == null) sideASets = a;
            if (sideBSets == null) sideBSets = b;
        }
    }

    public record SetPointItem(
        @NotNull @Min(1) @Max(9) Integer setNumber,
        @NotNull @Min(0) Integer sideAPoint,
        @NotNull @Min(0) Integer sideBPoint
    ) {}
}
