package com.tabletennis.app.domain.tournament;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.competition.*;
import com.tabletennis.app.domain.group.*;
import com.tabletennis.app.domain.match.*;
import com.tabletennis.app.domain.setscore.*;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class TournamentFinalizationService {
    private final TournamentRepository tournaments;
    private final CompetitionRepository competitions;
    private final MatchRepository matches;
    private final MatchParticipantRepository participants;
    private final SetScoreRepository scores;
    private final GroupRepository groups;
    private final GroupRankingService rankings;
    private final EntityManager em;
    public record Standing(int userId,int rank,int wins,int losses,int matches,int setDifference,int pointDifference) {}
    public record GroupResult(int groupId,List<GroupRankingService.Row> ranking) {}
    public record Stage(int competitionId,String competitionName,Status status,List<Integer> champions,List<Standing> standings,List<GroupResult> groups) {}
    public record Report(int tournamentYear,int tournamentId,String isFinalized,OffsetDateTime finalizedAt,List<Integer> champions,List<Stage> competitions,int matchCount,int completedMatches,int walkovers,int byes,int setCount,long totalPoints) {}
    private List<Competition> stages(int year,int id) {
        return competitions.findAll(Queries.<Competition>eq("tournamentYear",year).and(Queries.eq("tournamentId",id)),org.springframework.data.domain.Sort.by("competitionOrder","competitionId"));
    }
    private Tournament require(int year,int id) { return tournaments.findById(new TournamentId(year,id)).orElseThrow(()->new ApiException(ErrorCode.NOT_FOUND)); }
    private Tournament lock(int year,int id) {
        em.flush(); Tournament t=require(year,id); em.refresh(t,LockModeType.PESSIMISTIC_WRITE); return t;
    }
    private boolean finished(Match m) { return m.getStatus()==Status.COMPLETED || m.getStatus()==Status.WALKOVER; }
    @Transactional public Report finalizeTournament(int year,int id) {
        Tournament t=lock(year,id);
        if("Y".equals(t.getIsFinalized())) throw new ApiException(ErrorCode.CONFLICT,"Tournament is already finalized.");
        var stages=stages(year,id);
        if(stages.isEmpty() || stages.stream().anyMatch(c->c.getStatus()!=Status.COMPLETED)) throw new ApiException(ErrorCode.CONFLICT,"All competition stages must be completed.");
        for(var c:stages) if(matches.findAll(Queries.eq("competitionId",c.getCompetitionId())).stream().anyMatch(m->!finished(m) && m.getStatus()!=Status.CANCELLED))
            throw new ApiException(ErrorCode.CONFLICT,"Unfinished matches remain.");
        t.setIsFinalized("Y"); t.setFinalizedAt(OffsetDateTime.now()); return report(year,id);
    }
    @Transactional public void unfinalize(int year,int id,String reason,String actor) {
        Tournament t=lock(year,id);
        if(!"Y".equals(t.getIsFinalized())) throw new ApiException(ErrorCode.CONFLICT,"Tournament is not finalized.");
        t.setIsFinalized("N"); t.setFinalizedAt(null);
        org.slf4j.LoggerFactory.getLogger("ADMIN_AUDIT").info("actor={} tournamentYear={} tournamentId={} action=UNFINALIZE reason={}",actor,year,id,reason.replaceAll("[\\r\\n]"," "));
    }
    private static class Stats { int id,wins,losses,count,sets,points,rank,h2h; Stats(int id) {this.id=id;} }
    public Report report(int year,int id) {
        Tournament t=require(year,id); List<Stage> result=new ArrayList<>();
        int count=0,completed=0,walkovers=0,byes=0,setCount=0; long totalPoints=0;
        for(var c:stages(year,id)) {
            var games=matches.findAll(Queries.eq("competitionId",c.getCompetitionId())); count+=games.size();
            int maxRound=games.stream().map(Match::getMatchRound).filter(Objects::nonNull).mapToInt(Integer::intValue).max().orElse(0);
            Map<Integer,Stats> stats=new TreeMap<>(); Set<Integer> champions=new TreeSet<>();
            for(var m:games) {
                var lineup=participants.findAll(Queries.eq("matchId",m.getMatchId())); lineup.forEach(p->stats.computeIfAbsent(p.getUserId(),Stats::new));
                if(!finished(m)) continue;
                if(m.getStatus()==Status.WALKOVER) walkovers++; else completed++;
                boolean bye="Y".equals(m.getIsBye()); if(bye) byes++;
                var sets=scores.findAll(Queries.eq("matchId",m.getMatchId())); setCount+=sets.size();
                totalPoints+=sets.stream().mapToLong(s->(long)s.getSideAPoint()+s.getSideBPoint()).sum();
                int diff=sets.stream().mapToInt(s->s.getSideAPoint()-s.getSideBPoint()).sum();
                for(var p:lineup) {
                    Stats s=stats.get(p.getUserId()); boolean a=p.getSide()==Side.SIDE_A;
                    boolean won=m.getWinnerSide()!=null && m.getWinnerSide().name().equals(p.getSide().name());
                    if(!bye) { s.count++; if(won) s.wins++; else if(m.getWinnerSide()!=WinnerSide.DRAW) s.losses++; }
                    int setDiff=Objects.requireNonNullElse(m.getSideASets(),0)-Objects.requireNonNullElse(m.getSideBSets(),0);
                    s.sets+=a?setDiff:-setDiff; s.points+=a?diff:-diff;
                    if(c.getCompetitionType()==CompetitionType.SINGLE_ELIMINATION) {
                        if(won && m.getNextMatchId()==null && Objects.equals(m.getMatchRound(),maxRound)) { champions.add(s.id); s.rank=1; }
                        else if(!won) s.rank=(1<<Math.min(20,Math.max(0,maxRound-m.getMatchRound())))+1;
                    }
                }
            }
            List<Standing> standings=new ArrayList<>();
            if(c.getCompetitionType()==CompetitionType.SINGLE_ELIMINATION) {
                for(var s:stats.values()) if(s.rank>0) standings.add(new Standing(s.id,s.rank,s.wins,s.losses,s.count,s.sets,s.points));
                standings.sort(Comparator.comparingInt(Standing::rank).thenComparingInt(Standing::userId));
            } else {
                for(var m:games) if(finished(m) && !"Y".equals(m.getIsBye())) {
                    var lineup=participants.findAll(Queries.eq("matchId",m.getMatchId()));
                    for(var p:lineup) {
                        var s=stats.get(p.getUserId());
                        if(m.getWinnerSide()!=null && m.getWinnerSide().name().equals(p.getSide().name()) && lineup.stream().anyMatch(o->o.getSide()!=p.getSide() && stats.get(o.getUserId()).wins==s.wins)) s.h2h++;
                    }
                }
                var order=Comparator.comparingInt((Stats s)->s.wins).reversed().thenComparing(Comparator.comparingInt((Stats s)->s.h2h).reversed()).thenComparing(Comparator.comparingInt((Stats s)->s.sets).reversed()).thenComparing(Comparator.comparingInt((Stats s)->s.points).reversed());
                var ordered=stats.values().stream().sorted(order.thenComparingInt(s->s.id)).toList(); int rank=1;
                for(int i=0;i<ordered.size();i++) { var s=ordered.get(i); if(i==0 || order.compare(ordered.get(i-1),s)!=0) rank=i+1; standings.add(new Standing(s.id,rank,s.wins,s.losses,s.count,s.sets,s.points)); }
                if(c.getStatus()==Status.COMPLETED && c.getCompetitionType()==CompetitionType.ROUND_ROBIN) standings.stream().filter(s->s.rank()==1).forEach(s->champions.add(s.userId()));
            }
            var groupResults=groups.findAll(Queries.eq("competitionId",c.getCompetitionId())).stream().map(g->new GroupResult(g.getGroupId(),rankings.ranking(g.getGroupId()))).toList();
            result.add(new Stage(c.getCompetitionId(),c.getCompetitionName(),c.getStatus(),new ArrayList<>(champions),standings,groupResults));
        }
        List<Integer> champions=result.isEmpty()?List.of():result.get(result.size()-1).champions();
        return new Report(year,id,t.getIsFinalized(),t.getFinalizedAt(),champions,result,count,completed,walkovers,byes,setCount,totalPoints);
    }
}