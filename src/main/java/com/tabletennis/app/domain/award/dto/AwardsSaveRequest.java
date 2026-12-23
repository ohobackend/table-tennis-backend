package com.tabletennis.app.domain.award.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record AwardsSaveRequest(
    @NotNull(message = "awards 목록은 필수입니다.")
    List<@NotNull @Valid AwardInputItem> awards,
    Boolean confirmed
) {
    public record AwardInputItem(
        @NotNull(message = "순위(place)는 필수입니다.")
        @Min(value = 1, message = "순위는 1 이상이어야 합니다.")
        @Max(value = 10, message = "순위는 10 이하여야 합니다.")
        Integer place,

        @NotNull(message = "엔트리 ID(entryId)는 필수입니다.")
        @Positive(message = "유효한 entryId여야 합니다.")
        Long entryId
    ) {}
}
