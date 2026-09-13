package com.tabletennis.app.domain.match;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.competition.*;
import com.tabletennis.app.domain.participant.*;
import com.tabletennis.app.domain.ranking.RankingService;
import com.tabletennis.app.domain.team.*;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class BracketService {
    private final CompetitionGuard guard;
    private final CompetitionRepository competitions;
    private final MatchRepository matches;
    private final MatchService matchService;
    private final MatchAdvancementService advancement;
    private final TournamentParticipantRepository individuals;
    private final TournamentTeamRegistrationRepository registrations;
    private final TeamRosterRepository rosters;
    private final RankingService rankings;
    public record Generate(@Size(min=2,max=1024) List<@NotEmpty List<@NotNull @Positive Integer>> seeds) {}
    public record Round(int round,List<com.tabletennis.app.domain.match.dto.MatchResponse> matches) {}
    public List<Round> get(int id) {
        if(!competitions.existsById(id)) throw new ApiException(ErrorCode.NOT_FOUND);
        var grouped=new TreeMap<Integer,List<com.tabletennis.app.domain.match.dto.MatchResponse>>();
        for(var m:matches.findAll(Queries.eq("competitionId",id),org.springframework.data.domain.Sort.by("matchRound","matchNumber","matchId")))
            grouped.computeIfAbsent(m.getMatchRound(),key->new ArrayList<>()).add(matchService.response(m));
        return grouped.entrySet().stream().map(e->new Round(e.getKey(),e.getValue())).toList();
    }
    private List<List<Integer>> entrants(Competition c,Generate request) {
        var allowed=new ArrayList<List<Integer>>();
        if(c.getMatchFormat()==MatchFormat.TEAM) {
            for(var r:registrations.findByTournamentYearAndTournamentIdOrderByRegistrationId(c.getTournamentYear(),c.getTournamentId()))
                if(r.getStatus()==RegistrationStatus.APPROVED) allowed.add(rosters.findByRegistrationIdOrderByRosterId(r.getRegistrationId()).stream().map(TeamRoster::getUserId).toList());
        } else for(var p:individuals.findAll(Queries.<TournamentParticipant>eq("tournamentYear",c.getTournamentYear()).and(Queries.eq("tournamentId",c.getTournamentId()))))
            allowed.add(List.of(p.getUserId()));
        var supplied=request.seeds();
        if(supplied==null && c.getMatchFormat()==MatchFormat.DOUBLES) throw new ApiException(ErrorCode.VALIDATION_ERROR,"Doubles seeds must specify registered pairs.");
        var result=new ArrayList<>(supplied==null?allowed:supplied);
        Set<Integer> eligible=new HashSet<>(); allowed.forEach(eligible::addAll); Set<Integer> seen=new HashSet<>();
        for(var unit:result) {
            int minimum=c.getMatchFormat()==MatchFormat.TEAM?3:c.getMatchFormat()==MatchFormat.DOUBLES?2:1;
            if(unit.size()<minimum || unit.size()>100 || (c.getMatchFormat()!=MatchFormat.TEAM && unit.size()!=minimum)) throw new ApiException(ErrorCode.VALIDATION_ERROR,"Invalid entrant size.");
            if(c.getMatchFormat()==MatchFormat.TEAM && allowed.stream().noneMatch(a->new HashSet<>(a).equals(new HashSet<>(unit)))) throw new ApiException(ErrorCode.CONFLICT,"Team seeds must use approved rosters.");
            for(int user:unit) if(!eligible.contains(user) || !seen.add(user)) throw new ApiException(ErrorCode.CONFLICT,"Unregistered or duplicate entrant.");
        }
        if(result.size()<2 || result.size()>1024) throw new ApiException(ErrorCode.CONFLICT,"Bracket requires 2 to 1024 entrants.");
        if(supplied==null) {
            var stats=rankings.seedStats(new ArrayList<>(eligible));
            result.sort(Comparator.<List<Integer>>comparingDouble(ids->ids.stream().mapToDouble(u->stats.getOrDefault(u,new RankingService.SeedStats(0,0)).winRate()).average().orElse(0)).reversed()
                .thenComparingInt(ids->ids.stream().min(Integer::compareTo).orElseThrow()));
        }
        return result;
    }
    @Transactional public List<Round> generate(int id,Generate request) {
        Competition c=guard.lock(id);
        if(c.getCompetitionType()!=CompetitionType.SINGLE_ELIMINATION || "Y".equals(c.getHasGroups()) || c.getStatus()!=Status.SCHEDULED)
            throw new ApiException(ErrorCode.CONFLICT,"Bracket generation requires a scheduled single-elimination stage without groups.");
        if(matches.count(Queries.eq("competitionId",id))>0) throw new ApiException(ErrorCode.CONFLICT,"Bracket already contains matches.");
        var entries=entrants(c,request); int size=2; while(size<entries.size()) size*=2;
        List<Integer> seeds=new ArrayList<>(List.of(1,2));
        for(int width=4;width<=size;width*=2) {
            List<Integer> expanded=new ArrayList<>(); for(int seed:seeds) { expanded.add(seed); expanded.add(width+1-seed); } seeds=expanded;
        }
        List<List<Match>> rounds=new ArrayList<>();
        for(int count=size/2,round=1;count>=1;count/=2,round++) {
            var games=new ArrayList<Match>();
            for(int i=0;i<count;i++) {
                Match m=new Match(); m.setCompetitionId(id); m.setMatchRound(round); m.setMatchNumber(i+1);
                m.setStatus(Status.SCHEDULED); m.setSideASets(0); m.setSideBSets(0); m.setTotalSets(0); matches.saveAndFlush(m); games.add(m);
            }
            rounds.add(games);
        }
        for(int r=0;r<rounds.size()-1;r++) for(int i=0;i<rounds.get(r).size();i++) {
            Match m=rounds.get(r).get(i); m.setNextMatchId(rounds.get(r+1).get(i/2).getMatchId()); m.setNextMatchSlot(i%2==0?Side.SIDE_A:Side.SIDE_B);
        }
        for(int i=0;i<size;i++) {
            int seed=seeds.get(i); Match m=rounds.get(0).get(i/2);
            if(seed>entries.size()) { m.setIsBye("Y"); continue; }
            var unit=entries.get(seed-1); for(int p=0;p<unit.size();p++) advancement.addPlayer(m.getMatchId(),unit.get(p),i%2==0?Side.SIDE_A:Side.SIDE_B,p+1);
        }
        matches.flush();
        for(var m:rounds.get(0)) if("Y".equals(m.getIsBye())) { advancement.completeBye(m); advancement.advance(m); }
        return get(id);
    }
}