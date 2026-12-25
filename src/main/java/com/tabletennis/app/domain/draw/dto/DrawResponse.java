package com.tabletennis.app.domain.draw.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tabletennis.app.domain.entry.dto.EntryResponse;
import com.tabletennis.app.domain.match.dto.MatchResponse;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record DrawResponse(
    int competitionId,
    String competitionName,
    boolean hasDraw,
    long attendedEntryCount,
    boolean individualTeamMode,
    long attendedIndividualCount,
    Integer expectedAutoTeamCount,
    boolean autoTeamFormationPossible,
    List<Integer> expectedAutoTeamSizes,
    DrawSettings settings,
    List<DrawGroupItem> groups,
    List<DrawKnockoutRound> knockout
) {
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record DrawSettings(
        String format,
        Integer groupCount,
        Integer qualifyPerGroup,
        Integer bestOf,
        Integer tableCount,
        boolean spreadSameClub,
        boolean playAllSets
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record DrawGroupItem(
        int groupId,
        String groupName,
        List<EntryResponse> entries,
        List<MatchResponse> matches
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record DrawKnockoutRound(
        int round,
        String roundLabel,
        List<MatchResponse> matches
    ) {}
}
