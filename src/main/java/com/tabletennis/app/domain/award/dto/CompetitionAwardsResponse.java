package com.tabletennis.app.domain.award.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record CompetitionAwardsResponse(
    int competitionId,
    String competitionName,
    boolean confirmed,
    List<AwardItem> awards
) {
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record AwardItem(
        Long awardId,
        int place,
        String placeLabel,
        Long entryId,
        String displayName,
        String divisionLabel,
        String clubLabel
    ) {}
}
