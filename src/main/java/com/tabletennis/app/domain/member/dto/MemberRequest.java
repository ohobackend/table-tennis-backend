package com.tabletennis.app.domain.member.dto;

import jakarta.validation.constraints.*;

public record MemberRequest(
    @NotBlank(message = "이름은 필수입니다.")
    @Size(min = 1, max = 30, message = "이름은 1~30자여야 합니다.")
    String name,

    @NotBlank(message = "성별은 필수입니다.")
    @Pattern(regexp = "M|F", message = "성별은 M 또는 F여야 합니다.")
    String gender,

    @NotBlank(message = "관내부수는 필수입니다.")
    @Pattern(regexp = "^(-3|-2|-1|0|[1-9]|1[0-3])부$", message = "유효한 관내부수가 아닙니다. (-3부~13부)")
    String division,

    @Pattern(regexp = "^(ACE|[1-9]부|희망부)$", message = "유효한 오픈부수가 아닙니다. (ACE, 1부~9부, 희망부)")
    String openDivision,

    @Size(max = 50, message = "소속 클럽명은 최대 50자입니다.")
    String clubName,

    @Min(value = 1900, message = "출생연도는 1900년 이상이어야 합니다.")
    Integer birthYear,

    Boolean isLocal,

    Boolean isHopeEligible,

    @Size(max = 200, message = "비고는 최대 200자입니다.")
    String notes,

    @Positive(message = "유효한 userId여야 합니다.")
    Integer userId
) {
    public MemberRequest {
        if (openDivision != null && openDivision.isEmpty()) {
            openDivision = null;
        }
    }
}
