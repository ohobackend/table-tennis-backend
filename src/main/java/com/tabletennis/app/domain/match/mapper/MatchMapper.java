package com.tabletennis.app.domain.match.mapper;
import org.mapstruct.*;
import com.tabletennis.app.domain.match.*;
import com.tabletennis.app.domain.match.dto.*;
import com.tabletennis.app.domain.setscore.SetScore;
import java.util.List;
@Mapper(componentModel="spring",unmappedTargetPolicy=ReportingPolicy.IGNORE)
public interface MatchMapper {
    void update(MatchRequest request,@MappingTarget Match entity);
    @Mapping(target = "stage", source = "resolvedStage")
    @Mapping(target = "bestOf", source = "resolvedBestOf")
    MatchResponse response(
        Match entity,
        String resolvedStage,
        String groupName,
        Integer resolvedBestOf,
        String sideAName,
        String sideBName,
        String winnerName,
        List<MatchParticipant> participants,
        List<SetScore> sets
    );
}
