package com.tabletennis.app.domain.club.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record ClubRequest(
    @NotBlank(message = "클럽/동호회/단체명은 필수입니다.")
    @Size(max = 100, message = "클럽/동호회/단체명은 최대 100자입니다.")
    String name,

    @Size(max = 100, message = "지역은 최대 100자입니다.")
    String region,

    @Size(max = 50, message = "회장/대표명은 최대 50자입니다.")
    String representativeName,

    @Size(max = 50, message = "연락처는 최대 50자입니다.")
    String contact,

    @Min(value = 0, message = "인원 수는 0 이상이어야 합니다.")
    Integer memberCount,

    LocalDate establishedDate
) {}
