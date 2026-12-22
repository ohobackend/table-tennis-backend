package com.tabletennis.app.domain.tournament;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.audit.AuditLogService;
import com.tabletennis.app.domain.competition.*;
import com.tabletennis.app.domain.group.*;
import com.tabletennis.app.domain.match.*;
import com.tabletennis.app.domain.setscore.*;
import com.tabletennis.app.domain.user.User;
import com.tabletennis.app.domain.user.UserRepository;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TournamentFinalizationService {
    private final TournamentRepository tournaments;
    private final CompetitionRepository competitions;
    private final MatchRepository matches;
    private final MatchParticipantRepository participants;
    private final SetScoreRepository scores;
    private final GroupRepository groups;
    private final GroupRankingService rankings;
    private final UserRepository users;
    private final AuditLogService auditLogs;
    private final EntityManager em;

    public record PlayerSummary(int userId, String name) {}
    public record MostWins(String name, int wins) {}
    public record MostSets(String name, int sets) {}
    public record Standing(int userId, String name, int rank, int wins, int losses, int matches, int setDifference, int pointDifference) {}
    public record GroupResult(int groupId, List<GroupRankingService.Row> ranking) {}
    public record Stage(int competitionId, String competitionName, Status status, List<Integer> champions, List<Standing> standings, List<GroupResult> groups) {}
    public record Report(
        int tournamentYear,
        int tournamentId,
        String isFinalized,
        Boolean finalized,
        OffsetDateTime finalizedAt,
        List<Integer> champions,
        PlayerSummary champion,
        PlayerSummary runnerUp,
        List<PlayerSummary> thirdPlace,
        List<Stage> competitions,
        int matchCount,
        int totalMatches,
        int completedMatches,
        int cancelledMatches,
        int walkovers,
        int byes,
        int setCount,
        long totalPoints,
        long averageDurationSeconds,
        MostWins mostWins,
        MostSets mostSets,
        List<Standing> standings
    ) {}

    private List<Competition> stages(int year, int id) {
        return competitions.findAll(
            Queries.<Competition>eq("tournamentYear", year).and(Queries.eq("tournamentId", id)),
            org.springframework.data.domain.Sort.by("competitionOrder", "competitionId"));
    }

    private Tournament require(int year, int id) {
        return tournaments.findById(new TournamentId(year, id))
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    private Tournament lock(int year, int id) {
        em.flush();
        Tournament t = require(year, id);
        em.refresh(t, LockModeType.PESSIMISTIC_WRITE);
        return t;
    }

    private boolean finished(Match m) {
        return m.getStatus() == Status.COMPLETED || m.getStatus() == Status.WALKOVER;
    }

    @Transactional
    public Report finalizeTournament(int year, int id) {
        Tournament t = lock(year, id);
        if ("Y".equals(t.getIsFinalized())) throw new ApiException(ErrorCode.CONFLICT, "Tournament is already finalized.");
        var stages = stages(year, id);
        if (stages.isEmpty() || stages.stream().anyMatch(c -> c.getStatus() != Status.COMPLETED))
            throw new ApiException(ErrorCode.CONFLICT, "All competition stages must be completed.");
        for (var c : stages)
            if (matches.findAll(Queries.eq("competitionId", c.getCompetitionId())).stream()
                .anyMatch(m -> !finished(m) && m.getStatus() != Status.CANCELLED))
                throw new ApiException(ErrorCode.CONFLICT, "Unfinished matches remain.");
        t.setIsFinalized("Y");
        t.setFinalizedAt(OffsetDateTime.now(ZoneId.of("Asia/Seoul")));
        t.setStatus(Status.COMPLETED);
        auditLogs.record(year, id, "TOURNAMENT_FINALIZE", "tournament:" + year + "/" + id, "isFinalized=N", "isFinalized=Y", null);
        return report(year, id);
    }

    @Transactional
    public void unfinalize(int year, int id, String reason, String actor) {
        Tournament t = lock(year, id);
        if (!"Y".equals(t.getIsFinalized())) throw new ApiException(ErrorCode.CONFLICT, "Tournament is not finalized.");
        t.setIsFinalized("N");
        t.setFinalizedAt(null);
        t.setStatus(Status.IN_PROGRESS);
        org.slf4j.LoggerFactory.getLogger("ADMIN_AUDIT").info("actor={} tournamentYear={} tournamentId={} action=UNFINALIZE reason={}",
            actor, year, id, reason.replaceAll("[\\r\\n]", " "));
        auditLogs.record(year, id, "TOURNAMENT_UNFINALIZE", "tournament:" + year + "/" + id, "isFinalized=Y", "isFinalized=N", reason);
    }

    private static class Stats {
        int id, wins, losses, count, sets, points, rank, h2h, setsWon;
        Stats(int id) { this.id = id; }
    }

    private String playerName(Map<Integer, String> cache, int userId) {
        return cache.computeIfAbsent(userId, uid -> users.findById(uid)
            .map(u -> (u.getRealName() != null && !u.getRealName().isBlank()) ? u.getRealName() : u.getUserName())
            .orElse("User#" + uid));
    }

    public Report report(int year, int id) {
        Tournament t = require(year, id);
        List<Stage> result = new ArrayList<>();
        Map<Integer, String> names = new HashMap<>();
        Map<Integer, Integer> overallWins = new HashMap<>();
        Map<Integer, Integer> overallSetsWon = new HashMap<>();
        int count = 0, completed = 0, cancelled = 0, walkovers = 0, byes = 0, setCount = 0;
        long totalPoints = 0;
        long totalDurationSec = 0;
        int durationSamples = 0;

        for (var c : stages(year, id)) {
            var games = matches.findAll(Queries.eq("competitionId", c.getCompetitionId()));
            count += games.size();
            int maxRound = games.stream().map(Match::getMatchRound).filter(Objects::nonNull)
                .mapToInt(Integer::intValue).max().orElse(0);
            Map<Integer, Stats> stats = new TreeMap<>();
            Set<Integer> champions = new TreeSet<>();
            for (var m : games) {
                var lineup = participants.findAll(Queries.eq("matchId", m.getMatchId()));
                lineup.forEach(p -> stats.computeIfAbsent(p.getUserId(), Stats::new));
                if (m.getStatus() == Status.CANCELLED) {
                    cancelled++;
                    continue;
                }
                if (!finished(m)) continue;
                if (m.getStatus() == Status.WALKOVER) walkovers++;
                else completed++;
                boolean bye = "Y".equals(m.getIsBye());
                if (bye) byes++;

                OffsetDateTime endTs = m.getEndedAt() != null ? m.getEndedAt() : m.getCompletedAt();
                if (!bye && m.getStartedAt() != null && endTs != null && !endTs.isBefore(m.getStartedAt())) {
                    totalDurationSec += Duration.between(m.getStartedAt(), endTs).getSeconds();
                    durationSamples++;
                }

                var sets = scores.findAll(Queries.eq("matchId", m.getMatchId()));
                setCount += sets.size();
                totalPoints += sets.stream().mapToLong(s -> (long) s.getSideAPoint() + s.getSideBPoint()).sum();
                int diff = sets.stream().mapToInt(s -> s.getSideAPoint() - s.getSideBPoint()).sum();
                int sideASets = Objects.requireNonNullElse(m.getSideASets(), 0);
                int sideBSets = Objects.requireNonNullElse(m.getSideBSets(), 0);

                for (var p : lineup) {
                    Stats s = stats.get(p.getUserId());
                    boolean a = p.getSide() == Side.SIDE_A;
                    boolean won = m.getWinnerSide() != null && m.getWinnerSide().name().equals(p.getSide().name());
                    if (!bye) {
                        s.count++;
                        if (won) {
                            s.wins++;
                            overallWins.merge(s.id, 1, Integer::sum);
                        } else if (m.getWinnerSide() != WinnerSide.DRAW) {
                            s.losses++;
                        }
                        int wonSets = a ? sideASets : sideBSets;
                        s.setsWon += wonSets;
                        overallSetsWon.merge(s.id, wonSets, Integer::sum);
                    }
                    int setDiff = sideASets - sideBSets;
                    s.sets += a ? setDiff : -setDiff;
                    s.points += a ? diff : -diff;
                    if (c.getCompetitionType() == CompetitionType.SINGLE_ELIMINATION) {
                        if (won && m.getNextMatchId() == null && Objects.equals(m.getMatchRound(), maxRound)) {
                            champions.add(s.id);
                            s.rank = 1;
                        } else if (!won) {
                            s.rank = (1 << Math.min(20, Math.max(0, maxRound - m.getMatchRound()))) + 1;
                        }
                    }
                }
            }
            List<Standing> standings = new ArrayList<>();
            if (c.getCompetitionType() == CompetitionType.SINGLE_ELIMINATION) {
                for (var s : stats.values())
                    if (s.rank > 0)
                        standings.add(new Standing(s.id, playerName(names, s.id), s.rank, s.wins, s.losses, s.count, s.sets, s.points));
                standings.sort(Comparator.comparingInt(Standing::rank).thenComparingInt(Standing::userId));
            } else {
                for (var m : games)
                    if (finished(m) && !"Y".equals(m.getIsBye())) {
                        var lineup = participants.findAll(Queries.eq("matchId", m.getMatchId()));
                        for (var p : lineup) {
                            var s = stats.get(p.getUserId());
                            if (m.getWinnerSide() != null && m.getWinnerSide().name().equals(p.getSide().name())
                                && lineup.stream().anyMatch(o -> o.getSide() != p.getSide() && stats.get(o.getUserId()).wins == s.wins))
                                s.h2h++;
                        }
                    }
                var order = Comparator.comparingInt((Stats s) -> s.wins).reversed()
                    .thenComparing(Comparator.comparingInt((Stats s) -> s.h2h).reversed())
                    .thenComparing(Comparator.comparingInt((Stats s) -> s.sets).reversed())
                    .thenComparing(Comparator.comparingInt((Stats s) -> s.points).reversed());
                var ordered = stats.values().stream().sorted(order.thenComparingInt(s -> s.id)).toList();
                int rank = 1;
                for (int i = 0; i < ordered.size(); i++) {
                    var s = ordered.get(i);
                    if (i == 0 || order.compare(ordered.get(i - 1), s) != 0) rank = i + 1;
                    standings.add(new Standing(s.id, playerName(names, s.id), rank, s.wins, s.losses, s.count, s.sets, s.points));
                }
                if (c.getStatus() == Status.COMPLETED && c.getCompetitionType() == CompetitionType.ROUND_ROBIN)
                    standings.stream().filter(s -> s.rank() == 1).forEach(s -> champions.add(s.userId()));
            }
            var groupResults = groups.findAll(Queries.eq("competitionId", c.getCompetitionId())).stream()
                .map(g -> new GroupResult(g.getGroupId(), rankings.ranking(g.getGroupId()))).toList();
            result.add(new Stage(c.getCompetitionId(), c.getCompetitionName(), c.getStatus(), new ArrayList<>(champions), standings, groupResults));
        }

        List<Integer> champions = result.isEmpty() ? List.of() : result.get(result.size() - 1).champions();
        List<Standing> finalStandings = result.isEmpty() ? List.of() : result.get(result.size() - 1).standings();

        PlayerSummary champion = finalStandings.stream().filter(s -> s.rank() == 1).findFirst()
            .map(s -> new PlayerSummary(s.userId(), s.name())).orElse(null);
        PlayerSummary runnerUp = finalStandings.stream().filter(s -> s.rank() == 2).findFirst()
            .map(s -> new PlayerSummary(s.userId(), s.name())).orElse(null);
        List<PlayerSummary> thirdPlace = finalStandings.stream().filter(s -> s.rank() == 3)
            .map(s -> new PlayerSummary(s.userId(), s.name())).toList();

        long avgDurationSec = durationSamples > 0 ? totalDurationSec / durationSamples : 0L;

        MostWins mostWins = overallWins.entrySet().stream()
            .max(Comparator.comparingInt(Map.Entry<Integer, Integer>::getValue)
                .thenComparing(Map.Entry::getKey, Comparator.reverseOrder()))
            .map(e -> new MostWins(playerName(names, e.getKey()), e.getValue()))
            .orElse(null);

        MostSets mostSets = overallSetsWon.entrySet().stream()
            .max(Comparator.comparingInt(Map.Entry<Integer, Integer>::getValue)
                .thenComparing(Map.Entry::getKey, Comparator.reverseOrder()))
            .map(e -> new MostSets(playerName(names, e.getKey()), e.getValue()))
            .orElse(null);

        boolean finalized = "Y".equals(t.getIsFinalized());
        return new Report(
            year, id, t.getIsFinalized(), finalized, t.getFinalizedAt(),
            champions, champion, runnerUp, thirdPlace, result,
            count, count, completed, cancelled, walkovers, byes, setCount, totalPoints,
            avgDurationSec, mostWins, mostSets, finalStandings
        );
    }
}
