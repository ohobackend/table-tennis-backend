package com.tabletennis.app.domain.entry.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record EntryResponse(
    Long entryId,
    Integer entryNo,
    String entryKind,
    String teamGenerationType,
    Integer teamNo,
    String teamName,
    String displayName,
    List<EntryMemberItem> members,
    String divisionLabel,
    String clubLabel,
    String eligibilityStatus,
    String eligibilityMessage,
    boolean attended,
    Integer seedNumber
) {
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record EntryMemberItem(
        Long memberId,
        String name,
        String gender,
        String division,
        String openDivision,
        String clubName,
        boolean isLocal
    ) {}
}
