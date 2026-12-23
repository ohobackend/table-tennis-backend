package com.tabletennis.app.domain.tournament.mapper;

import com.tabletennis.app.domain.tournament.*;
import com.tabletennis.app.domain.tournament.dto.*;
import org.mapstruct.*;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface TournamentMapper {
    @Mapping(target = "isClosed", defaultValue = "N")
    @Mapping(target = "courtCount", defaultValue = "8")
    @Mapping(target = "allowPublicResults", defaultValue = "true")
    @Mapping(target = "defaultCompetitionType", defaultValue = "GROUP_STAGE")
    @Mapping(target = "status", ignore = true)
    void update(TournamentRequest request, @MappingTarget Tournament entity);

    @Mapping(target = "tournamentYear", source = "entity.id.tournamentYear")
    @Mapping(target = "tournamentId", source = "entity.id.tournamentId")
    TournamentResponse response(
        Tournament entity,
        Long currentParticipants,
        int competitionCount,
        Long totalMatches,
        Long completedMatches,
        double progressRate
    );
}
