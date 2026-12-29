package com.tabletennis.app.domain.group;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.competition.CompetitionGuard;
import com.tabletennis.app.domain.match.*;
import com.tabletennis.app.domain.setscore.*;
import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class GroupRankingService {
    private final GroupRepository groups;
    private final GroupParticipantRepository participants;
    private final MatchRepository matches;
    private final MatchParticipantRepository players;
    private final SetScoreRepository scores;
    private final CompetitionGuard guard;
    private final EntityManager em;
    private final com.tabletennis.app.domain.audit.AuditLogService auditLogs;
    private final com.tabletennis.app.domain.standings.CompetitionStandingsService standingsService;
    private final com.tabletennis.app.domain.entry.CompetitionEntryRepository entries;
    private final com.tabletennis.app.domain.user.UserRepository userRepository;
    public record Manual(@NotNull @Positive Integer userId,@NotNull @Positive Integer rank) {}
    public record Finalize(List<@NotNull @Valid Manual> manualOrder,@Size(max=500) String tieBreakNote) {}
    public record Reason(@NotBlank @Size(max=500) String reason) {}
    public record Row(
        int userId,
        List<Integer> userIds,
        Long entryId,
        String displayName,
        int rank,
        int played,
        int wins,
        int losses,
        int setsWon,
        int setsLost,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
        Double setRatio,
        String setRatioDisplay,
        String status,
        int headToHead,
        int setDifference,
        int pointDifference,
        boolean isTied
    ) {}
    private static class Stats {
        int id,played,wins,losses,draws,setsWon,setsLost,h2h,sets,points;
        Stats(int id) { this.id=id; }
    }
    private Group require(int id) { return groups.findById(id).orElseThrow(()->new ApiException(ErrorCode.NOT_FOUND)); }
    private List<GroupParticipant> members(int id) { return participants.findAll((r,q,b)->b.equal(r.get("id").get("groupId"),id)); }
    private boolean finished(Match m) { return m.getStatus()==Status.COMPLETED || m.getStatus().name().equals("WALKOVER"); }
    public List<Row> ranking(int id) {
        Group g=require(id);
        var membership=members(id);
        if(membership.isEmpty()) {
            var gs = standingsService.computeGroupStanding(g);
            if(!gs.rows().isEmpty()) {
                var gsRows = gs.rows();
                List<Row> mapped = new ArrayList<>(gsRows.size());
                for (int i = 0; i < gsRows.size(); i++) {
                    var r = gsRows.get(i);
                    boolean rowTied = (i > 0 && gsRows.get(i - 1).rank() == r.rank())
                        || (i + 1 < gsRows.size() && gsRows.get(i + 1).rank() == r.rank());
                    mapped.add(new Row(
                        r.entryId() != null ? r.entryId().intValue() : 0,
                        List.of(),
                        r.entryId(),
                        r.displayName(),
                        r.rank(),
                        r.played(),
                        r.wins(),
                        r.losses(),
                        r.setsWon(),
                        r.setsLost(),
                        r.setRatio(),
                        r.setRatioDisplay(),
                        r.status(),
                        0,
                        r.setsWon() - r.setsLost(),
                        0,
                        rowTied
                    ));
                }
                return mapped;
            }
        }
        Map<Integer,Stats> table=new TreeMap<>();
        Map<Integer,Integer> unit=new HashMap<>(); membership.forEach(p->unit.put(p.getId().getUserId(),p.getId().getUserId()));
        var allGames=matches.findAll(Queries.eq("groupId",id));
        var competition=em.find(com.tabletennis.app.domain.competition.Competition.class,g.getCompetitionId());
        boolean team=competition.getMatchFormat()==MatchFormat.TEAM;
        if(team) {
            @SuppressWarnings("unchecked") List<Object[]> roster=em.createNativeQuery("select tr.user_id,r.team_id from team_roster tr join tournament_team_registration r on r.registration_id=tr.registration_id where r.tournament_year=:year and r.tournament_id=:id and r.status='APPROVED'")
                .setParameter("year",competition.getTournamentYear()).setParameter("id",competition.getTournamentId()).getResultList();
            Map<Integer,List<Integer>> teams=new HashMap<>();
            for(var row:roster) { int user=((Number)row[0]).intValue(); if(unit.containsKey(user)) teams.computeIfAbsent(((Number)row[1]).intValue(),k->new ArrayList<>()).add(user); }
            for(var ids:teams.values()) { int key=Collections.min(ids); ids.forEach(user->unit.put(user,key)); }
        }
        // A multi-player side is one ranking unit. Use its smallest user ID as the manual-order key.
        for(var game:team?List.<Match>of():allGames) {
            var lineup=players.findAll(Queries.eq("matchId",game.getMatchId()));
            for(Side side:Side.values()) {
                var ids=lineup.stream().filter(p->p.getSide()==side).map(MatchParticipant::getUserId).toList();
                if(ids.isEmpty()) continue;
                if(ids.stream().anyMatch(u->!unit.containsKey(u))) throw new ApiException(ErrorCode.CONFLICT,"Match contains a player outside its group.");
                int representative=ids.stream().mapToInt(Integer::intValue).min().orElseThrow();
                for(int user:ids) {
                    int old=unit.get(user);
                    if(old!=user && old!=representative) throw new ApiException(ErrorCode.CONFLICT,"Group partners must remain consistent.");
                    unit.put(user,representative);
                }
            }
        }
        Map<Integer,List<Integer>> units=new TreeMap<>();
        unit.forEach((user,key)->units.computeIfAbsent(key,k->new ArrayList<>()).add(user));
        units.values().forEach(Collections::sort); units.keySet().forEach(key->table.put(key,new Stats(key)));        if(competition.getMatchFormat()==MatchFormat.DOUBLES) for(var game:allGames) {
            var lineup=players.findAll(Queries.eq("matchId",game.getMatchId()));
            for(Side side:Side.values()) {
                var ids=lineup.stream().filter(p->p.getSide()==side).map(MatchParticipant::getUserId).sorted().toList();
                if(!ids.isEmpty() && !ids.equals(units.get(unit.get(ids.get(0))))) throw new ApiException(ErrorCode.CONFLICT,"Group doubles partners must remain consistent.");
            }
        }
        var allGroupGames=matches.findAll(Queries.eq("groupId",id));
        var games=allGroupGames.stream().filter(this::finished).toList();
        boolean allFinished = !allGroupGames.isEmpty() && allGroupGames.stream().filter(m -> m.getStatus() != Status.CANCELLED).allMatch(this::finished);
        Map<Integer,List<MatchParticipant>> lineups=new HashMap<>();
        for(var m:games) {
            var lineup=players.findAll(Queries.eq("matchId",m.getMatchId())); lineups.put(m.getMatchId(),lineup);
            int pointDiff=scores.findAll(Queries.eq("matchId",m.getMatchId())).stream().mapToInt(s->s.getSideAPoint()-s.getSideBPoint()).sum();
            int aSets = Objects.requireNonNullElse(m.getSideASets(),0);
            int bSets = Objects.requireNonNullElse(m.getSideBSets(),0);
            int setDiff=aSets - bSets;
            for(var p:lineup.stream().collect(java.util.stream.Collectors.toMap(p->unit.get(p.getUserId()),p->p,(a,b)->a)).values()) {
                Stats s=table.get(unit.get(p.getUserId()));
                if(s==null) throw new ApiException(ErrorCode.CONFLICT,"Match contains a player outside its group.");
                boolean a=p.getSide()==Side.SIDE_A;
                s.played++;
                if(m.getWinnerSide()!=null && m.getWinnerSide().name().equals(p.getSide().name())) s.wins++;
                else if(m.getWinnerSide()==WinnerSide.DRAW) s.draws++;
                else s.losses++;
                s.setsWon += a ? aSets : bSets;
                s.setsLost += a ? bSets : aSets;
                s.sets+=a?setDiff:-setDiff; s.points+=a?pointDiff:-pointDiff;
            }
        }
        // Mini-league wins among players with the same total wins; no non-transitive pairwise comparator.
        for(var m:games) for(var p:lineups.get(m.getMatchId()).stream().collect(java.util.stream.Collectors.toMap(p->unit.get(p.getUserId()),p->p,(a,b)->a)).values()) {
            Stats s=table.get(unit.get(p.getUserId()));
            if(m.getWinnerSide()!=null && m.getWinnerSide().name().equals(p.getSide().name()) &&
                lineups.get(m.getMatchId()).stream().anyMatch(o->o.getSide()!=p.getSide() && table.get(unit.get(o.getUserId())).wins==s.wins)) s.h2h++;
        }
        Comparator<Stats> order=Comparator.comparingInt((Stats s)->s.wins).reversed()
            .thenComparing(Comparator.comparingInt((Stats s)->s.h2h).reversed())
            .thenComparing(Comparator.comparingInt((Stats s)->s.sets).reversed())
            .thenComparing(Comparator.comparingInt((Stats s)->s.points).reversed());
        var sorted=table.values().stream().sorted(order.thenComparingInt(s->s.id)).toList();
        List<com.tabletennis.app.domain.standings.HeadToHeadTieBreakHelper.DirectMatch> directMatches = new ArrayList<>();
        for (var m : games) {
            var lineup = lineups.getOrDefault(m.getMatchId(), List.of());
            Integer sideAUnit = lineup.stream().filter(p -> p.getSide() == Side.SIDE_A).map(p -> unit.get(p.getUserId())).findFirst().orElse(null);
            Integer sideBUnit = lineup.stream().filter(p -> p.getSide() == Side.SIDE_B).map(p -> unit.get(p.getUserId())).findFirst().orElse(null);
            if (sideAUnit != null && sideBUnit != null) {
                directMatches.add(new com.tabletennis.app.domain.standings.HeadToHeadTieBreakHelper.DirectMatch(sideAUnit, sideBUnit, m.getWinnerSide()));
            }
        }
        var resolved = com.tabletennis.app.domain.standings.HeadToHeadTieBreakHelper.resolve(
            sorted,
            1,
            s -> (long) s.id,
            s -> new com.tabletennis.app.domain.standings.HeadToHeadTieBreakHelper.OverallRecord(s.wins, s.losses, s.draws, s.setsWon, s.setsLost),
            directMatches,
            order,
            Comparator.comparingInt(s -> s.id)
        );
        Map<Integer,Integer> saved=new HashMap<>();
        membership.forEach(p->{ if(p.getGroupRank()!=null) saved.put(p.getId().getUserId(),p.getGroupRank()); });
        Set<Integer> allUids = new HashSet<>();
        units.values().forEach(allUids::addAll);
        Map<Integer, String> userNames = new HashMap<>();
        for(var u : userRepository.findAllById(allUids)) {
            userNames.put(u.getUserId(), (u.getRealName() != null && !u.getRealName().isBlank()) ? u.getRealName() : u.getUserName());
        }
        boolean isFin = "Y".equals(g.getIsFinalized());
        List<Row> result=new ArrayList<>();
        for(var item : resolved) {
            Stats s=item.item();
            int rank=item.rank();
            boolean tied=item.tied();
            String dispName = units.get(s.id).stream().map(uid -> userNames.getOrDefault(uid, "User#" + uid))
                .collect(java.util.stream.Collectors.joining(" / "));
            Double setRatio;
            String setRatioDisplay;
            if(s.setsLost == 0 && s.setsWon > 0) {
                setRatio = null;
                setRatioDisplay = "∞";
            } else if(s.setsLost == 0) {
                setRatio = 0.0;
                setRatioDisplay = "0.00";
            } else {
                double raw = (double) s.setsWon / s.setsLost;
                setRatio = Math.round(raw * 100.0) / 100.0;
                setRatioDisplay = String.format(Locale.ROOT, "%.2f", raw);
            }
            String rowStatus = (isFin || (allFinished && !tied)) ? "CONFIRMED" : "PROVISIONAL";
            result.add(new Row(
                s.id,
                units.get(s.id),
                null,
                dispName,
                isFin?saved.getOrDefault(s.id,rank):rank,
                s.played,
                s.wins,
                s.losses,
                s.setsWon,
                s.setsLost,
                setRatio,
                setRatioDisplay,
                rowStatus,
                s.h2h,
                s.sets,
                s.points,
                tied
            ));
        }
        return result.stream().sorted(Comparator.comparingInt(Row::rank).thenComparingInt(Row::userId)).toList();
    }
    @Transactional public List<Row> recalculate(int id) {
        guard.group(id); var rows=ranking(id); save(id,rows.stream().collect(java.util.stream.Collectors.toMap(Row::userId,Row::rank))); return rows;
    }
    private void save(int id,Map<Integer,Integer> ranks) {
        var membership = members(id);
        if (membership.isEmpty()) {
            var groupEntries = entries.findByGroupIdOrderByGroupOrderAscEntryNoAsc(id);
            OffsetDateTime now = OffsetDateTime.now(ZoneId.of("Asia/Seoul"));
            for (var e : groupEntries) {
                Integer r = ranks.get(e.getEntryId().intValue());
                if (r != null) {
                    e.setGroupRank(r);
                    e.setUpdatedAt(now);
                }
            }
            return;
        }
        Map<Integer,Integer> all=new HashMap<>(); for(var row:ranking(id)) for(int user:row.userIds()) all.put(user,ranks.get(row.userId())); for(var p:membership) { p.setGroupRank(all.get(p.getId().getUserId())); p.setUpDate(LocalDate.now(ZoneId.of("Asia/Seoul"))); }
    }
    @Transactional public List<Row> finalizeGroup(int id,Finalize request) {
        Group g=guard.group(id); var games=matches.findAll(Queries.eq("groupId",id));
        if(games.isEmpty() || games.stream().anyMatch(m->!finished(m))) throw new ApiException(ErrorCode.CONFLICT,"All group matches must be completed or walkovers.");
        var rows=ranking(id); if(rows.isEmpty()) throw new ApiException(ErrorCode.CONFLICT,"Group is empty.");
        var manual=request.manualOrder()==null?List.<Manual>of():request.manualOrder();
        Map<Integer,Integer> ranks=new HashMap<>(); rows.forEach(r->ranks.put(r.userId(),r.rank()));
        var tied=rows.stream().filter(Row::isTied).toList();
        if(!tied.isEmpty() && (request.tieBreakNote()==null || request.tieBreakNote().isBlank())) throw new ApiException(ErrorCode.VALIDATION_ERROR,"A tie-break note is required.");
        Set<Integer> seen=new HashSet<>();
        for(var m:manual) {
            Row row=rows.stream().filter(r->r.userId()==m.userId()).findFirst().orElseThrow(()->new ApiException(ErrorCode.VALIDATION_ERROR));
            long size=rows.stream().filter(r->r.rank()==row.rank()).count();
            if(!row.isTied() || !seen.add(m.userId()) || m.rank()<row.rank() || m.rank()>=row.rank()+size) throw new ApiException(ErrorCode.VALIDATION_ERROR,"Manual ranks must only resolve the tied positions.");
            ranks.put(m.userId(),m.rank());
        }
        if(seen.size()!=tied.size() || new HashSet<>(ranks.values()).size()!=rows.size()) throw new ApiException(ErrorCode.VALIDATION_ERROR,"Provide every tied player once with unique ranks.");
        save(id,ranks); g.setIsFinalized("Y"); g.setFinalizedAt(OffsetDateTime.now()); g.setTieBreakNote(request.tieBreakNote());
        var comp=em.find(com.tabletennis.app.domain.competition.Competition.class,g.getCompetitionId());
        if(comp!=null) auditLogs.record(comp.getTournamentYear(),comp.getTournamentId(),"GROUP_FINALIZE","group:"+id,"isFinalized=N","isFinalized=Y",request.tieBreakNote());
        return ranking(id);
    }
    @Transactional public void unfinalize(int id,String reason,String actor) {
        Group g=require(id); var comp=guard.lock(g.getCompetitionId()); em.refresh(g,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if(!"Y".equals(g.getIsFinalized())) throw new ApiException(ErrorCode.CONFLICT,"Group is not finalized.");
        g.setIsFinalized("N"); g.setFinalizedAt(null); g.setTieBreakNote(null);
        org.slf4j.LoggerFactory.getLogger("ADMIN_AUDIT").info("actor={} groupId={} action=UNFINALIZE reason={}",actor,id,reason.replaceAll("[\\r\\n]"," "));
        auditLogs.record(comp.getTournamentYear(),comp.getTournamentId(),"GROUP_UNFINALIZE","group:"+id,"isFinalized=Y","isFinalized=N",reason);
    }
}
