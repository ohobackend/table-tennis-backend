package com.tabletennis.app.domain.member.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record MemberBulkResponse(
    int totalCount,
    int createdCount,
    int skippedCount,
    int failedCount,
    List<MemberResponse> created,
    List<MemberBulkError> errors
) {
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record MemberBulkError(
        int index,
        String name,
        String message
    ) {}
}
