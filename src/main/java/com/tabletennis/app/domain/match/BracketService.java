package com.tabletennis.app.domain.match;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.audit.AuditLogService;
import com.tabletennis.app.domain.competition.*;
import com.tabletennis.app.domain.group.*;
import com.tabletennis.app.domain.participant.*;
import com.tabletennis.app.domain.ranking.RankingService;
import com.tabletennis.app.domain.team.*;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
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
    private final GroupRepository groups;
    private final GroupParticipantRepository groupParticipants;
    private final GroupRankingService groupRankings;
    private final AuditLogService auditLogs;

    public record Generate(
        @Size(min = 2, max = 1024) List<@NotEmpty List<@NotNull @Positive Integer>> seeds,
        @Pattern(regexp = "ROUND_ROBIN|SINGLE_ELIMINATION|GROUP_STAGE") String bracketType,
        @Positive Integer qualifyPerGroup,
        @Positive Integer knockoutSize,
        @Size(max = 50) String seedPlacement,
        @Pattern(regexp = "AUTO|MANUAL") String byePolicy,
        Boolean regenerate,
        @Size(max = 500) String reason
    ) {}

    public record Round(int round, List<com.tabletennis.app.domain.match.dto.MatchResponse> matches) {}

    public List<Round> get(int id) {
        if (!competitions.existsById(id)) throw new ApiException(ErrorCode.NOT_FOUND);
        var grouped = new TreeMap<Integer, List<com.tabletennis.app.domain.match.dto.MatchResponse>>();
        for (var m : matches.findAll(Queries.eq("competitionId", id),
            org.springframework.data.domain.Sort.by("matchRound", "matchNumber", "matchId"))) {
            grouped.computeIfAbsent(m.getMatchRound(), key -> new ArrayList<>()).add(matchService.response(m));
        }
        return grouped.entrySet().stream().map(e -> new Round(e.getKey(), e.getValue())).toList();
    }

    private List<List<Integer>> entrants(Competition c, Generate request) {
        var allowed = new ArrayList<List<Integer>>();
        if (c.getMatchFormat() == MatchFormat.TEAM) {
            for (var r : registrations.findByTournamentYearAndTournamentIdOrderByRegistrationId(c.getTournamentYear(), c.getTournamentId()))
                if (r.getStatus() == RegistrationStatus.APPROVED)
                    allowed.add(rosters.findByRegistrationIdOrderByRosterId(r.getRegistrationId()).stream().map(TeamRoster::getUserId).toList());
        } else {
            for (var p : individuals.findAll(Queries.<TournamentParticipant>eq("tournamentYear", c.getTournamentYear())
                .and(Queries.eq("tournamentId", c.getTournamentId()))
                .and(Queries.eq("status", "ACTIVE")))) {
                allowed.add(List.of(p.getUserId()));
            }
        }
        var supplied = request.seeds();
        if (supplied == null && request.qualifyPerGroup() != null) {
            List<List<Integer>> qualified = qualifyFromGroups(c, request.qualifyPerGroup());
            if (!qualified.isEmpty()) supplied = qualified;
        }
        if (supplied == null && c.getMatchFormat() == MatchFormat.DOUBLES)
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Doubles seeds must specify registered pairs.");
        var result = new ArrayList<>(supplied == null ? allowed : supplied);
        Set<Integer> eligible = new HashSet<>();
        allowed.forEach(eligible::addAll);
        Set<Integer> seen = new HashSet<>();
        for (var unit : result) {
            int minimum = c.getMatchFormat() == MatchFormat.TEAM ? 3 : c.getMatchFormat() == MatchFormat.DOUBLES ? 2 : 1;
            if (unit.size() < minimum || unit.size() > 100 || (c.getMatchFormat() != MatchFormat.TEAM && unit.size() != minimum))
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "Invalid entrant size.");
            if (c.getMatchFormat() == MatchFormat.TEAM && allowed.stream().noneMatch(a -> new HashSet<>(a).equals(new HashSet<>(unit))))
                throw new ApiException(ErrorCode.CONFLICT, "Team seeds must use approved rosters.");
            for (int user : unit)
                if (!eligible.contains(user) || !seen.add(user))
                    throw new ApiException(ErrorCode.CONFLICT, "Unregistered or duplicate entrant.");
        }
        if (result.size() < 2 || result.size() > 1024)
            throw new ApiException(ErrorCode.CONFLICT, "Bracket requires 2 to 1024 entrants.");
        if (supplied == null) {
            if ("RANDOM".equalsIgnoreCase(request.seedPlacement())) {
                Collections.shuffle(result);
            } else {
                var stats = rankings.seedStats(new ArrayList<>(eligible));
                result.sort(Comparator.<List<Integer>>comparingDouble(ids -> ids.stream()
                        .mapToDouble(u -> stats.getOrDefault(u, new RankingService.SeedStats(0, 0)).winRate()).average().orElse(0)).reversed()
                    .thenComparingInt(ids -> ids.stream().min(Integer::compareTo).orElseThrow()));
            }
        }
        return result;
    }

    private List<List<Integer>> qualifyFromGroups(Competition c, int qualifyPerGroup) {
        List<Group> targetGroups = groups.findAll(Queries.eq("competitionId", c.getCompetitionId()),
            org.springframework.data.domain.Sort.by("groupId"));
        if (targetGroups.isEmpty()) {
            var priorStages = competitions.findAll(
                Queries.<Competition>eq("tournamentYear", c.getTournamentYear())
                    .and(Queries.eq("tournamentId", c.getTournamentId()))
                    .and(Queries.eq("hasGroups", "Y")),
                org.springframework.data.domain.Sort.by("competitionOrder", "competitionId"));
            if (!priorStages.isEmpty()) {
                int sourceCid = priorStages.get(priorStages.size() - 1).getCompetitionId();
                targetGroups = groups.findAll(Queries.eq("competitionId", sourceCid),
                    org.springframework.data.domain.Sort.by("groupId"));
            }
        }
        List<List<Integer>> qualified = new ArrayList<>();
        for (Group g : targetGroups) {
            var rows = groupRankings.ranking(g.getGroupId());
            int count = 0;
            for (var row : rows) {
                if (count >= qualifyPerGroup) break;
                qualified.add(row.userIds());
                count++;
            }
        }
        return qualified;
    }

    @Transactional
    public List<Round> generate(int id, Generate request) {
        Competition c = guard.lock(id);
        CompetitionType effectiveType = request.bracketType() != null
            ? CompetitionType.valueOf(request.bracketType())
            : c.getCompetitionType();

        boolean isRegenerate = Boolean.TRUE.equals(request.regenerate());
        var existing = matches.findAll(Queries.eq("competitionId", id));
        if (!existing.isEmpty()) {
            if (!isRegenerate) {
                throw new ApiException(ErrorCode.CONFLICT, "Bracket already contains matches.");
            }
            boolean hasCompleted = existing.stream().anyMatch(advancement::finished);
            if (hasCompleted && (request.reason() == null || request.reason().isBlank())) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "완료된 경기가 있는 대진표를 재생성하려면 사유(reason)가 필요합니다.");
            }
            for (var m : existing) {
                m.setNextMatchId(null);
                m.setNextMatchSlot(null);
            }
            matches.flush();
            matches.deleteAll(existing);
            matches.flush();
        } else {
            if (c.getStatus() != Status.SCHEDULED) {
                throw new ApiException(ErrorCode.CONFLICT, "Bracket generation requires a scheduled stage.");
            }
        }

        if (c.getStatus() == Status.COMPLETED || c.getStatus() == Status.CANCELLED) {
            throw new ApiException(ErrorCode.CONFLICT, "종료되거나 취소된 경기 단계에서는 대진표를 생성할 수 없습니다.");
        }

        if (effectiveType == CompetitionType.SINGLE_ELIMINATION) {
            if ("Y".equals(c.getHasGroups()) && request.qualifyPerGroup() == null) {
                throw new ApiException(ErrorCode.CONFLICT, "Bracket generation requires a scheduled single-elimination stage without groups.");
            }
            generateSingleElimination(c, request);
        } else if (effectiveType == CompetitionType.ROUND_ROBIN) {
            generateRoundRobin(c, request);
        } else if (effectiveType == CompetitionType.GROUP_STAGE) {
            generateGroupStage(c);
        } else {
            throw new ApiException(ErrorCode.CONFLICT, "지원하지 않는 대진표 유형입니다.");
        }

        auditLogs.record(
            c.getTournamentYear(), c.getTournamentId(),
            isRegenerate ? "BRACKET_REGENERATE" : "BRACKET_GENERATE",
            "competition:" + id,
            isRegenerate ? "matches=" + existing.size() : null,
            "type=" + effectiveType + ",byePolicy=" + (request.byePolicy() != null ? request.byePolicy() : "AUTO"),
            request.reason()
        );
        return get(id);
    }

    private void generateSingleElimination(Competition c, Generate request) {
        int id = c.getCompetitionId();
        var entries = entrants(c, request);
        int size = 2;
        while (size < entries.size()) size *= 2;
        if (request.knockoutSize() != null) {
            int ks = request.knockoutSize();
            if (ks < entries.size() || ks > 1024 || (ks & (ks - 1)) != 0) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "knockoutSize는 참가자 수 이상의 2의 거듭제곱이어야 합니다.");
            }
            size = ks;
        }
        List<Integer> seeds = new ArrayList<>(List.of(1, 2));
        for (int width = 4; width <= size; width *= 2) {
            List<Integer> expanded = new ArrayList<>();
            for (int seed : seeds) {
                expanded.add(seed);
                expanded.add(width + 1 - seed);
            }
            seeds = expanded;
        }
        List<List<Match>> rounds = new ArrayList<>();
        int orderSeq = 1;
        for (int count = size / 2, round = 1; count >= 1; count /= 2, round++) {
            var games = new ArrayList<Match>();
            for (int i = 0; i < count; i++) {
                Match m = new Match();
                m.setCompetitionId(id);
                m.setMatchRound(round);
                m.setMatchNumber(i + 1);
                m.setMatchOrder(orderSeq++);
                m.setStatus(Status.SCHEDULED);
                m.setSideASets(0);
                m.setSideBSets(0);
                m.setTotalSets(0);
                matches.saveAndFlush(m);
                games.add(m);
            }
            rounds.add(games);
        }
        for (int r = 0; r < rounds.size() - 1; r++) {
            for (int i = 0; i < rounds.get(r).size(); i++) {
                Match m = rounds.get(r).get(i);
                m.setNextMatchId(rounds.get(r + 1).get(i / 2).getMatchId());
                m.setNextMatchSlot(i % 2 == 0 ? Side.SIDE_A : Side.SIDE_B);
            }
        }
        for (int i = 0; i < size; i++) {
            int seed = seeds.get(i);
            Match m = rounds.get(0).get(i / 2);
            if (seed > entries.size()) {
                m.setIsBye("Y");
                continue;
            }
            var unit = entries.get(seed - 1);
            for (int p = 0; p < unit.size(); p++)
                advancement.addPlayer(m.getMatchId(), unit.get(p), i % 2 == 0 ? Side.SIDE_A : Side.SIDE_B, p + 1);
        }
        matches.flush();
        if (!"MANUAL".equals(request.byePolicy())) {
            for (var m : rounds.get(0)) {
                if ("Y".equals(m.getIsBye())) {
                    advancement.completeBye(m);
                    advancement.advance(m);
                }
            }
        }
    }

    private void generateRoundRobin(Competition c, Generate request) {
        int id = c.getCompetitionId();
        var entries = entrants(c, request);
        int seq = 1;
        for (int i = 0; i < entries.size(); i++) {
            for (int j = i + 1; j < entries.size(); j++) {
                Match m = new Match();
                m.setCompetitionId(id);
                m.setMatchRound(1);
                m.setMatchNumber(seq);
                m.setMatchOrder(seq);
                m.setStatus(Status.SCHEDULED);
                m.setSideASets(0);
                m.setSideBSets(0);
                m.setTotalSets(0);
                matches.saveAndFlush(m);
                var unitA = entries.get(i);
                var unitB = entries.get(j);
                for (int p = 0; p < unitA.size(); p++) advancement.addPlayer(m.getMatchId(), unitA.get(p), Side.SIDE_A, p + 1);
                for (int p = 0; p < unitB.size(); p++) advancement.addPlayer(m.getMatchId(), unitB.get(p), Side.SIDE_B, p + 1);
                seq++;
            }
        }
        matches.flush();
    }

    private void generateGroupStage(Competition c) {
        int id = c.getCompetitionId();
        var compGroups = groups.findAll(Queries.eq("competitionId", id), org.springframework.data.domain.Sort.by("groupId"));
        if (compGroups.isEmpty()) {
            throw new ApiException(ErrorCode.CONFLICT, "조 편성이 완료된 후 조별 리그 대진표를 생성할 수 있습니다.");
        }
        int seq = 1;
        for (Group g : compGroups) {
            var members = groupParticipants.findAll((root, q, b) -> b.equal(root.get("id").get("groupId"), g.getGroupId()))
                .stream().map(gp -> gp.getId().getUserId()).sorted().toList();
            for (int i = 0; i < members.size(); i++) {
                for (int j = i + 1; j < members.size(); j++) {
                    Match m = new Match();
                    m.setCompetitionId(id);
                    m.setGroupId(g.getGroupId());
                    m.setMatchRound(1);
                    m.setMatchNumber(seq);
                    m.setMatchOrder(seq);
                    m.setStatus(Status.SCHEDULED);
                    m.setSideASets(0);
                    m.setSideBSets(0);
                    m.setTotalSets(0);
                    matches.saveAndFlush(m);
                    advancement.addPlayer(m.getMatchId(), members.get(i), Side.SIDE_A, 1);
                    advancement.addPlayer(m.getMatchId(), members.get(j), Side.SIDE_B, 1);
                    seq++;
                }
            }
        }
        matches.flush();
    }
}
