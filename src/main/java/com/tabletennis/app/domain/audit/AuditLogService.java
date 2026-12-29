package com.tabletennis.app.domain.audit;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.competition.Competition;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import com.tabletennis.app.domain.group.Group;
import com.tabletennis.app.domain.group.GroupRepository;
import com.tabletennis.app.domain.match.Match;
import com.tabletennis.app.domain.match.MatchRepository;
import com.tabletennis.app.domain.setscore.SetScore;
import com.tabletennis.app.domain.setscore.SetScoreRepository;
import com.tabletennis.app.domain.tournament.Tournament;
import com.tabletennis.app.domain.tournament.TournamentId;
import com.tabletennis.app.domain.tournament.TournamentRepository;
import com.tabletennis.app.domain.user.User;
import com.tabletennis.app.domain.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditLogService {
    private final AuditLogRepository repository;
    private final TournamentRepository tournaments;
    private final UserRepository users;
    private final CompetitionRepository competitions;
    private final GroupRepository groups;
    private final MatchRepository matches;
    private final SetScoreRepository setScores;

    public record AuditLogResponse(
        Long id,
        OffsetDateTime createdAt,
        String actorName,
        String action,
        String target,
        String targetLabel,
        String beforeValue,
        String afterValue,
        String reason
    ) {}

    public ApiResponse<List<AuditLogResponse>> list(int year, int id, int page, int size) {
        TournamentId currentTournamentId = new TournamentId(year, id);
        Tournament currentTournament = tournaments.findById(currentTournamentId)
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        var result = repository.findByTournamentYearAndTournamentIdOrderByCreatedAtDescIdDesc(
            year, id, PageRequest.of(safePage - 1, safeSize));
        List<AuditLog> logs = result.getContent();
        Map<String, String> labels = resolveTargetLabels(logs, currentTournament);
        var content = logs.stream().map(a -> new AuditLogResponse(
            a.getId(), a.getCreatedAt(), a.getActorName(), a.getAction(),
            a.getTarget(), labels.get(a.getTarget()), a.getBeforeValue(), a.getAfterValue(), a.getReason()
        )).toList();
        return ApiResponse.page(content, safePage, safeSize, result.getTotalElements());
    }

    private Map<String, String> resolveTargetLabels(List<AuditLog> logs, Tournament currentTournament) {
        if (logs.isEmpty()) {
            return Map.of();
        }

        Set<Integer> groupIds = new HashSet<>();
        Set<Integer> competitionIds = new HashSet<>();
        Set<Integer> matchIds = new HashSet<>();
        Set<Integer> setIds = new HashSet<>();
        Set<Integer> userIds = new HashSet<>();
        Set<TournamentId> tournamentIds = new HashSet<>();

        Map<String, ParsedTarget> parsedByTarget = new HashMap<>();
        for (AuditLog log : logs) {
            String target = log.getTarget();
            if (target == null || target.isBlank() || parsedByTarget.containsKey(target)) {
                continue;
            }
            ParsedTarget parsed = parseTarget(target);
            if (parsed == null) {
                continue;
            }
            parsedByTarget.put(target, parsed);
            switch (parsed.kind()) {
                case GROUP -> groupIds.add(parsed.primaryId());
                case COMPETITION -> competitionIds.add(parsed.primaryId());
                case MATCH -> matchIds.add(parsed.primaryId());
                case MATCH_SET -> {
                    matchIds.add(parsed.primaryId());
                    setIds.add(parsed.secondaryId());
                }
                case USER -> userIds.add(parsed.primaryId());
                case TOURNAMENT -> tournamentIds.add(new TournamentId(parsed.primaryId(), parsed.secondaryId()));
            }
        }

        if (parsedByTarget.isEmpty()) {
            return Map.of();
        }

        Map<Integer, Match> matchMap = new HashMap<>();
        if (!matchIds.isEmpty()) {
            for (Match m : matches.findAllById(matchIds)) {
                matchMap.put(m.getMatchId(), m);
                if (m.getCompetitionId() != null) {
                    competitionIds.add(m.getCompetitionId());
                }
                if (m.getGroupId() != null) {
                    groupIds.add(m.getGroupId());
                }
            }
        }

        Map<Integer, SetScore> setMap = new HashMap<>();
        if (!setIds.isEmpty()) {
            for (SetScore s : setScores.findAllById(setIds)) {
                setMap.put(s.getSetId(), s);
            }
        }

        Map<Integer, Group> groupMap = new HashMap<>();
        if (!groupIds.isEmpty()) {
            for (Group g : groups.findAllById(groupIds)) {
                groupMap.put(g.getGroupId(), g);
                if (g.getCompetitionId() != null) {
                    competitionIds.add(g.getCompetitionId());
                }
            }
        }

        Map<Integer, Competition> competitionMap = new HashMap<>();
        if (!competitionIds.isEmpty()) {
            for (Competition c : competitions.findAllById(competitionIds)) {
                competitionMap.put(c.getCompetitionId(), c);
            }
        }

        Map<Integer, User> userMap = new HashMap<>();
        if (!userIds.isEmpty()) {
            for (User u : users.findAllById(userIds)) {
                userMap.put(u.getUserId(), u);
            }
        }

        Map<TournamentId, Tournament> tournamentMap = new HashMap<>();
        if (currentTournament != null && currentTournament.getId() != null) {
            tournamentMap.put(currentTournament.getId(), currentTournament);
        }
        Set<TournamentId> missingTournamentIds = new HashSet<>();
        for (TournamentId tid : tournamentIds) {
            if (!tournamentMap.containsKey(tid)) {
                missingTournamentIds.add(tid);
            }
        }
        if (!missingTournamentIds.isEmpty()) {
            for (Tournament t : tournaments.findAllById(missingTournamentIds)) {
                tournamentMap.put(t.getId(), t);
            }
        }

        Map<String, String> labels = new HashMap<>();
        for (var entry : parsedByTarget.entrySet()) {
            String label = formatTargetLabel(
                entry.getValue(), competitionMap, groupMap, matchMap, setMap, userMap, tournamentMap
            );
            if (label != null) {
                labels.put(entry.getKey(), label);
            }
        }
        return labels;
    }

    private String formatTargetLabel(
        ParsedTarget parsed,
        Map<Integer, Competition> competitionMap,
        Map<Integer, Group> groupMap,
        Map<Integer, Match> matchMap,
        Map<Integer, SetScore> setMap,
        Map<Integer, User> userMap,
        Map<TournamentId, Tournament> tournamentMap
    ) {
        return switch (parsed.kind()) {
            case GROUP -> formatGroupLabel(groupMap.get(parsed.primaryId()), competitionMap);
            case COMPETITION -> {
                Competition c = competitionMap.get(parsed.primaryId());
                yield c != null ? nonBlank(c.getCompetitionName()) : null;
            }
            case MATCH -> formatMatchLabel(matchMap.get(parsed.primaryId()), competitionMap, groupMap);
            case MATCH_SET -> {
                String matchLabel = formatMatchLabel(matchMap.get(parsed.primaryId()), competitionMap, groupMap);
                if (matchLabel == null) {
                    yield null;
                }
                SetScore set = setMap.get(parsed.secondaryId());
                yield (set != null && set.getSetNumber() != null)
                    ? matchLabel + " " + set.getSetNumber() + "세트"
                    : matchLabel;
            }
            case USER -> {
                User u = userMap.get(parsed.primaryId());
                if (u == null) {
                    yield null;
                }
                String realName = nonBlank(u.getRealName());
                yield realName != null ? realName : nonBlank(u.getUserName());
            }
            case TOURNAMENT -> {
                Tournament t = tournamentMap.get(new TournamentId(parsed.primaryId(), parsed.secondaryId()));
                yield t != null ? nonBlank(t.getTournamentName()) : null;
            }
        };
    }

    private String formatGroupLabel(Group group, Map<Integer, Competition> competitionMap) {
        if (group == null) {
            return null;
        }
        Competition comp = group.getCompetitionId() != null ? competitionMap.get(group.getCompetitionId()) : null;
        String compName = comp != null ? nonBlank(comp.getCompetitionName()) : null;
        String groupName = nonBlank(group.getGroupName());
        if (compName != null && groupName != null) {
            return compName + " · " + groupName;
        }
        return groupName != null ? groupName : compName;
    }

    private String formatMatchLabel(
        Match match,
        Map<Integer, Competition> competitionMap,
        Map<Integer, Group> groupMap
    ) {
        if (match == null) {
            return null;
        }
        Competition comp = match.getCompetitionId() != null ? competitionMap.get(match.getCompetitionId()) : null;
        String compName = comp != null ? nonBlank(comp.getCompetitionName()) : null;
        Group group = match.getGroupId() != null ? groupMap.get(match.getGroupId()) : null;
        String groupName = group != null ? nonBlank(group.getGroupName()) : null;

        String matchPart = match.getMatchNumber() != null
            ? match.getMatchNumber() + "경기"
            : nonBlank(match.getMatchCode());

        if (groupName != null) {
            String prefix = compName != null ? compName + " · " + groupName : groupName;
            return matchPart != null ? prefix + " " + matchPart : prefix;
        }

        String roundPart = nonBlank(match.getRoundLabel());
        if (roundPart == null && match.getMatchRound() != null) {
            roundPart = match.getMatchRound() + "R";
        }

        List<String> parts = new ArrayList<>(3);
        if (compName != null) {
            parts.add(compName);
        }
        if (roundPart != null) {
            parts.add(roundPart);
        }
        if (matchPart != null) {
            parts.add(matchPart);
        }
        return parts.isEmpty() ? null : String.join(" ", parts);
    }

    private enum TargetKind {
        GROUP, COMPETITION, MATCH, MATCH_SET, USER, TOURNAMENT
    }

    private record ParsedTarget(TargetKind kind, Integer primaryId, Integer secondaryId) {}

    private static ParsedTarget parseTarget(String target) {
        String trimmed = target.trim();
        if (trimmed.startsWith("group:")) {
            Integer id = parseInt(trimmed.substring("group:".length()));
            return id != null ? new ParsedTarget(TargetKind.GROUP, id, null) : null;
        }
        if (trimmed.startsWith("competition:")) {
            Integer id = parseInt(trimmed.substring("competition:".length()));
            return id != null ? new ParsedTarget(TargetKind.COMPETITION, id, null) : null;
        }
        if (trimmed.startsWith("match:")) {
            String rest = trimmed.substring("match:".length());
            int setIdx = rest.indexOf("/set:");
            if (setIdx >= 0) {
                Integer matchId = parseInt(rest.substring(0, setIdx));
                Integer setId = parseInt(rest.substring(setIdx + "/set:".length()));
                return (matchId != null && setId != null)
                    ? new ParsedTarget(TargetKind.MATCH_SET, matchId, setId)
                    : null;
            }
            Integer matchId = parseInt(rest);
            return matchId != null ? new ParsedTarget(TargetKind.MATCH, matchId, null) : null;
        }
        if (trimmed.startsWith("user:")) {
            Integer id = parseInt(trimmed.substring("user:".length()));
            return id != null ? new ParsedTarget(TargetKind.USER, id, null) : null;
        }
        if (trimmed.startsWith("tournament:")) {
            String rest = trimmed.substring("tournament:".length());
            int slashIdx = rest.indexOf('/');
            if (slashIdx > 0) {
                Integer year = parseInt(rest.substring(0, slashIdx));
                Integer tid = parseInt(rest.substring(slashIdx + 1));
                return (year != null && tid != null)
                    ? new ParsedTarget(TargetKind.TOURNAMENT, year, tid)
                    : null;
            }
            return null;
        }
        return null;
    }

    private static Integer parseInt(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String nonBlank(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @Transactional
    public void record(int year, int tournamentId, String action, String target,
                       String beforeValue, String afterValue, String reason) {
        recordWithActor(year, tournamentId, currentActorName(), action, target, beforeValue, afterValue, reason);
    }

    @Transactional
    public void recordWithActor(int year, int tournamentId, String actorName, String action, String target,
                                String beforeValue, String afterValue, String reason) {
        AuditLog log = new AuditLog();
        log.setTournamentYear(year);
        log.setTournamentId(tournamentId);
        log.setCreatedAt(OffsetDateTime.now(ZoneId.of("Asia/Seoul")));
        log.setActorName(actorName != null && !actorName.isBlank() ? actorName : "SYSTEM");
        log.setAction(action);
        log.setTarget(target);
        log.setBeforeValue(beforeValue);
        log.setAfterValue(afterValue);
        log.setReason(reason);
        repository.save(log);
    }

    private String currentActorName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || auth.getName().isBlank()) {
            return "SYSTEM";
        }
        String subject = auth.getName();
        try {
            int userId = Integer.parseInt(subject);
            return users.findById(userId)
                .map(u -> u.getRealName() != null && !u.getRealName().isBlank() ? u.getRealName() : u.getUserName())
                .orElse("ADMIN(" + subject + ")");
        } catch (NumberFormatException ignored) {
            return subject;
        }
    }
}
