package com.tabletennis.app.domain.member.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record MemberBulkRequest(
    @NotEmpty(message = "일괄 등록할 선수 목록은 최소 1건 이상이어야 합니다.")
    @Size(min = 1, max = 500, message = "일괄 등록은 최소 1건에서 최대 500건까지 가능합니다.")
    List<MemberRequest> members,

    @Pattern(regexp = "^(SKIP|ALLOW|FAIL)$", message = "onDuplicate는 SKIP, ALLOW, FAIL 중 하나여야 합니다.")
    String onDuplicate
) {
    public MemberBulkRequest {
        if (onDuplicate != null && onDuplicate.isBlank()) {
            onDuplicate = null;
        }
    }

    public String resolvedOnDuplicate() {
        return onDuplicate != null ? onDuplicate : "ALLOW";
    }
}
