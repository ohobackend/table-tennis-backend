package com.tabletennis.app.domain.draw.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record DrawGroupsUpdateRequest(
    @NotEmpty(message = "groups는 비어 있을 수 없습니다.")
    List<@NotNull @Valid GroupAssignment> groups
) {
    public record GroupAssignment(
        @NotNull(message = "groupId는 필수입니다.")
        Integer groupId,

        @NotNull(message = "entryIds는 필수입니다.")
        List<@NotNull Long> entryIds
    ) {}
}
