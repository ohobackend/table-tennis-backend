package com.tabletennis.app.domain.group;
import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.competition.Competition;
import com.tabletennis.app.domain.participant.*;
import com.tabletennis.app.domain.ranking.RankingService;
import com.tabletennis.app.domain.team.*;
import com.tabletennis.app.domain.tournament.TournamentService;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class AutoAssignService {
    private final EntityManager em; private final com.tabletennis.app.domain.competition.CompetitionGuard guard;
    private final TournamentService tournaments;
    private final GroupRepository groups;
    private final GroupParticipantRepository participants;
    private final TournamentParticipantRepository individuals;
    private final TournamentTeamRegistrationRepository teams;
    private final TeamRosterRepository rosters;
    private final RankingService rankings;
    private record Unit(int id,List<Integer> userIds) {}
    public record AssignedGroup(Integer groupId,String groupName,List<Integer> userIds,List<Integer> teamIds) {}

    @Transactional public List<AssignedGroup> assign(int competitionId,com.tabletennis.app.domain.group.dto.GroupRequests.AutoAssign request) {
        Competition c=guard.lock(competitionId);
        if(c==null) throw new ApiException(ErrorCode.NOT_FOUND);
        tournaments.lock(c.getTournamentYear(),c.getTournamentId());
        if(!"Y".equals(c.getHasGroups()) || c.getStatus()!=Status.SCHEDULED)
            throw new ApiException(ErrorCode.CONFLICT,"조 편성을 사용하는 예정된 경기 단계만 자동 배정할 수 있습니다.");
        if(groups.count(Queries.eq("competitionId",competitionId))>0)
            throw new ApiException(ErrorCode.CONFLICT,"이미 조 편성이 있습니다. 기존 조를 삭제한 뒤 다시 요청하세요.");
        List<Unit> units=load(c);
        if(units.isEmpty()) throw new ApiException(ErrorCode.CONFLICT,"배정할 참가자가 없습니다.");
        int players=units.stream().mapToInt(u->u.userIds().size()).sum();
        Integer capacity=c.getPlayersPerGroup();
        int count;
        if(request.groupCount()!=null) count=request.groupCount();
        else {
            if(capacity==null) throw new ApiException(ErrorCode.VALIDATION_ERROR,"groupCount 또는 조당 인원 설정이 필요합니다.");
            count=(players-1)/capacity+1;
        }
        if(count>units.size() || count>1000)
            throw new ApiException(ErrorCode.CONFLICT,"참가 단위 수보다 많은 조 또는 1000개를 초과하는 조를 생성할 수 없습니다.");
        if(capacity!=null && ((long)count*capacity<players || units.stream().anyMatch(u->u.userIds().size()>capacity)))
            throw new ApiException(ErrorCode.CONFLICT,"조 정원이 부족합니다.");
        if(request.seedByRanking()) {
            var stats=rankings.seedStats(units.stream().flatMap(u->u.userIds().stream()).toList());
            units.sort(Comparator.<Unit>comparingDouble(u->u.userIds().stream()
                .mapToDouble(id->stats.getOrDefault(id,new RankingService.SeedStats(0,0)).winRate()).average().orElse(0)).reversed()
                .thenComparing(Comparator.<Unit>comparingLong(u->u.userIds().stream()
                    .mapToLong(id->stats.getOrDefault(id,new RankingService.SeedStats(0,0)).matches()).sum()).reversed())
                .thenComparingInt(Unit::id));
        } else Collections.shuffle(units);
        List<List<Unit>> buckets=new ArrayList<>();
        for(int i=0;i<count;i++) buckets.add(new ArrayList<>());
        for(int i=0;i<units.size();i++) {
            int offset=i%count;
            int target=(i/count)%2==0?offset:count-1-offset;
            buckets.get(target).add(units.get(i));
        }
        if(capacity!=null && buckets.stream().anyMatch(b->b.stream().mapToInt(u->u.userIds().size()).sum()>capacity))
            throw new ApiException(ErrorCode.CONFLICT,"팀 로스터를 유지한 배정이 조 정원을 초과합니다. 조 수 또는 조당 인원을 조정하세요.");
        LocalDate today=LocalDate.now(ZoneId.of("Asia/Seoul"));
        List<AssignedGroup> result=new ArrayList<>();
        for(int i=0;i<count;i++) {
            Group g=new Group(); g.setCompetitionId(competitionId); g.setGroupName((i+1)+"조"); g.setCreatDate(today); g.setUpDate(today);
            groups.saveAndFlush(g);
            var ids=buckets.get(i).stream().flatMap(u->u.userIds().stream()).toList();
            for(int userId:ids) {
                GroupParticipant p=new GroupParticipant(); p.setId(new GroupParticipantId(g.getGroupId(),userId));
                p.setCreatDate(today); p.setUpDate(today); participants.save(p);
            }
            result.add(new AssignedGroup(g.getGroupId(),g.getGroupName(),ids,
                c.getMatchFormat()==MatchFormat.TEAM?buckets.get(i).stream().map(Unit::id).toList():List.of()));
        }
        participants.flush();
        return result;
    }
    private List<Unit> load(Competition c) {
        List<Unit> result=new ArrayList<>();
        if(c.getMatchFormat()==MatchFormat.TEAM) {
            for(var t:teams.findByTournamentYearAndTournamentIdOrderByRegistrationId(c.getTournamentYear(),c.getTournamentId())) {
                if(t.getStatus()!=RegistrationStatus.APPROVED) continue;
                var ids=rosters.findByRegistrationIdOrderByRosterId(t.getRegistrationId()).stream().map(TeamRoster::getUserId).toList();
                if(!ids.isEmpty()) result.add(new Unit(t.getTeamId(),ids));
            }
        } else {
            for(var p:individuals.findAll(Queries.<TournamentParticipant>eq("tournamentYear",c.getTournamentYear()).and(Queries.eq("tournamentId",c.getTournamentId()))))
                result.add(new Unit(p.getUserId(),List.of(p.getUserId())));
        }
        return result;
    }
}
