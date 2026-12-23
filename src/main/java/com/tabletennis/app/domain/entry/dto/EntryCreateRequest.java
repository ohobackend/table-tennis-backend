package com.tabletennis.app.domain.entry.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public record EntryCreateRequest(
    @NotEmpty(message = "memberIds는 최소 1명 이상이어야 합니다.")
    List<@NotNull @Positive Long> memberIds,
    @Positive(message = "시드 번호는 1 이상이어야 합니다.")
    Integer seedNumber,
    @Size(max = 200, message = "비고는 최대 200자입니다.")
    String notes,
    Boolean attended
) {}
