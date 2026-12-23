package com.tabletennis.app.domain.match;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.response.*;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.audit.AuditLogService;
import com.tabletennis.app.domain.competition.*;
import com.tabletennis.app.domain.group.*;
import com.tabletennis.app.domain.match.dto.*;
import com.tabletennis.app.domain.match.dto.MatchOperationsRequests.*;
import com.tabletennis.app.domain.match.mapper.*;
import com.tabletennis.app.domain.participant.ParticipantService;
import com.tabletennis.app.domain.setscore.*;
import com.tabletennis.app.domain.tournament.*;
import com.tabletennis.app.domain.user.UserService;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MatchService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final CompetitionGuard guard;
    private final MatchAdvancementService advancement;
    private final com.tabletennis.app.domain.team.TeamRegistrationService teamRegistrations;
    private final MatchRepository repository;
    private final MatchParticipantRepository participants;
    private final SetScoreRepository sets;
    private final CompetitionService competitions;
    private final GroupRepository groups;
    private final GroupParticipantRepository memberships;
    private final ParticipantService registrations;
    private final UserService users;
    private final MatchMapper mapper;
    private final EntityManager em;
    private final TournamentRepository tournamentRepository;
    private final TournamentRuleRepository ruleRepository;
    private final CompetitionEntryDisplayResolver entryDisplayResolver;
    private final com.tabletennis.app.domain.user.UserRepository userRepository;
    private final AuditLogService auditLogs;

    @Value("${match.sets-to-win}")
    private int defaultSetsToWin;

    public Match require(int id) {
        return repository.findById(id).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    public Match lock(int id) {
        Match m = require(id);
        guard.match(m);
        em.refresh(m, LockModeType.PESSIMISTIC_WRITE);
        return m;
    }

    private int resolveBestOf(Match m) {
        if (m.getBestOf() != null) return m.getBestOf();
        Competition c = competitions.require(m.getCompetitionId());
        if (c.getDrawBestOf() != null) return c.getDrawBestOf();
        return ruleRepository.findById(new TournamentId(c.getTournamentYear(), c.getTournamentId()))
            .map(TournamentRule::getBestOf)
            .orElse(defaultSetsToWin * 2 - 1);
    }

    public MatchResponse response(Match m) {
        var mps = participants.findAll(Queries.eq("matchId", m.getMatchId()), Sort.by("side", "participantOrder"));
        var matchSets = sets.findAll(Queries.eq("matchId", m.getMatchId()), Sort.by("setNumber"));
        String resolvedStage = m.getStage() != null ? m.getStage() : (m.getGroupId() != null ? "GROUP" : "KNOCKOUT");
        String groupName = m.getGroupId() != null
            ? groups.findById(m.getGroupId()).map(Group::getGroupName).orElse(null)
            : null;
        int resolvedBestOf = resolveBestOf(m);

        String sideAName = null;
        String sideBName = null;
        if (m.getSideAEntryId() != null || m.getSideBEntryId() != null) {
            List<Long> ids = new ArrayList<>(2);
            if (m.getSideAEntryId() != null) ids.add(m.getSideAEntryId());
            if (m.getSideBEntryId() != null) ids.add(m.getSideBEntryId());
            Map<Long, String> names = entryDisplayResolver.resolveDisplayNames(ids);
            sideAName = m.getSideAEntryId() != null ? names.get(m.getSideAEntryId()) : null;
            sideBName = m.getSideBEntryId() != null ? names.get(m.getSideBEntryId()) : null;
        } else if (!mps.isEmpty()) {
            Set<Integer> uids = new HashSet<>();
            for (MatchParticipant mp : mps) uids.add(mp.getUserId());
            Map<Integer, String> userNames = new HashMap<>();
            for (var u : userRepository.findAllById(uids)) {
                String nm = (u.getRealName() != null && !u.getRealName().isBlank()) ? u.getRealName() : u.getUserName();
                userNames.put(u.getUserId(), nm);
            }
            List<String> aNames = mps.stream().filter(p -> p.getSide() == Side.SIDE_A)
                .map(p -> userNames.get(p.getUserId())).filter(Objects::nonNull).toList();
            List<String> bNames = mps.stream().filter(p -> p.getSide() == Side.SIDE_B)
                .map(p -> userNames.get(p.getUserId())).filter(Objects::nonNull).toList();
            if (!aNames.isEmpty()) sideAName = String.join(" / ", aNames);
            if (!bNames.isEmpty()) sideBName = String.join(" / ", bNames);
        }

        String winnerName = null;
        if (m.getWinnerSide() == WinnerSide.SIDE_A) winnerName = sideAName;
        else if (m.getWinnerSide() == WinnerSide.SIDE_B) winnerName = sideBName;

        return mapper.response(m, resolvedStage, groupName, resolvedBestOf, sideAName, sideBName, winnerName, mps, matchSets);
    }

    public MatchResponse get(int id) {
        return response(require(id));
    }

    public ApiResponse<List<MatchResponse>> list(
        int competitionId,
        String stage,
        Integer groupId,
        Status status,
        int page,
        int size,
        String sort
    ) {
        competitions.require(competitionId);
        org.springframework.data.jpa.domain.Specification<Match> spec = Queries.eq("competitionId", competitionId);
        if (stage != null && !stage.isBlank()) {
            String st = stage.trim().toUpperCase(Locale.ROOT);
            if (!Set.of("GROUP", "KNOCKOUT").contains(st)) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "stage는 GROUP 또는 KNOCKOUT이어야 합니다.");
            }
            if ("GROUP".equals(st)) {
                spec = spec.and((r, q, b) -> b.or(
                    b.equal(r.get("stage"), "GROUP"),
                    b.and(b.isNull(r.get("stage")), b.isNotNull(r.get("groupId")))
                ));
            } else {
                spec = spec.and((r, q, b) -> b.or(
                    b.equal(r.get("stage"), "KNOCKOUT"),
                    b.and(b.isNull(r.get("stage")), b.isNull(r.get("groupId")))
                ));
            }
        }
        if (groupId != null) {
            spec = spec.and(Queries.eq("groupId", groupId));
        }
        if (status != null) {
            spec = spec.and(Queries.eq("status", status));
        }
        if (page < 0 || size < 1 || size > 500) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "유효하지 않은 페이지 요청입니다.");
        }
        int pageIdx = page == 0 ? 0 : page - 1;
        Sort parsedSort = Queries.parseSort(
            sort,
            "matchOrder",
            Set.of("matchId", "matchRound", "matchNumber", "matchOrder", "scheduledAt", "rotation", "matchCode", "courtNumber")
        ).and(Sort.by(Sort.Direction.ASC, "matchId"));
        var p = repository.findAll(spec, org.springframework.data.domain.PageRequest.of(pageIdx, size, parsedSort));
        return ApiResponse.page(p.map(this::response).getContent(), page, size, p.getTotalElements());
    }

    private void validate(MatchRequest r, Integer currentId) {
        Competition c = guard.lock(r.competitionId());
        if (c.getStatus() == Status.CANCELLED || c.getStatus() == Status.COMPLETED)
            throw new ApiException(ErrorCode.CONFLICT, "종료된 경기 단계입니다.");
        if (r.groupId() != null) {
            Group g = guard.group(r.groupId());
            if (!g.getCompetitionId().equals(c.getCompetitionId()) || !"Y".equals(c.getHasGroups()))
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "다른 경기 단계의 조입니다.");
        } else if ("Y".equals(c.getHasGroups()))
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "조를 선택해야 합니다.");
        Set<Integer> ids = new HashSet<>();
        Set<String> slots = new HashSet<>();
        if (c.getMatchFormat() == MatchFormat.TEAM)
            teamRegistrations.validateMatch(c.getTournamentYear(), c.getTournamentId(), r);
        for (var p : r.participants()) {
            users.require(p.userId());
            if (!ids.add(p.userId()) || !slots.add(p.side() + ":" + p.participantOrder()))
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "중복 선수 또는 순서입니다.");
            if (c.getMatchFormat() != MatchFormat.TEAM && !registrations.registered(c.getTournamentYear(), c.getTournamentId(), p.userId()))
                throw new ApiException(ErrorCode.CONFLICT, "대회 미등록 선수입니다.");
            if (r.groupId() != null && !memberships.existsById(new GroupParticipantId(r.groupId(), p.userId())))
                throw new ApiException(ErrorCode.CONFLICT, "조에 등록되지 않은 선수입니다.");
        }
        long a = r.participants().stream().filter(p -> p.side() == Side.SIDE_A).count();
        long b = r.participants().size() - a;
        int count = c.getMatchFormat() == MatchFormat.SINGLES ? 1 : 2;
        if (c.getMatchFormat() == MatchFormat.TEAM ? (a < 3 || b < 3) : (a != count || b != count))
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "경기 방식에 맞지 않는 참가 인원입니다.");
        if (r.nextMatchId() == null && r.nextMatchSlot() != null)
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "A destination is required for nextMatchSlot.");
        if (r.nextMatchId() != null) {
            Set<Integer> visited = new HashSet<>();
            Integer cursor = r.nextMatchId();
            while (cursor != null) {
                if (Objects.equals(cursor, currentId) || !visited.add(cursor))
                    throw new ApiException(ErrorCode.VALIDATION_ERROR, "대진표 순환 연결입니다.");
                Match next = require(cursor);
                if (!next.getCompetitionId().equals(r.competitionId()))
                    throw new ApiException(ErrorCode.VALIDATION_ERROR, "다음 경기는 같은 단계여야 합니다.");
                cursor = next.getNextMatchId();
            }
        }
    }

    private void assign(Match m, MatchRequest r) {
        for (var p : r.participants()) {
            MatchParticipant mp = new MatchParticipant();
            mp.setMatchId(m.getMatchId());
            mp.setUserId(p.userId());
            mp.setSide(p.side());
            mp.setParticipantOrder(p.participantOrder());
            mp.setCreatDate(LocalDate.now(SEOUL));
            mp.setUpDate(LocalDate.now(SEOUL));
            participants.save(mp);
        }
    }

    @Transactional
    public MatchResponse create(MatchRequest r) {
        validate(r, null);
        Match m = new Match();
        mapper.update(r, m);
        m.setVersion(null);
        m.setStatus(Status.SCHEDULED);
        m.setSideASets(0);
        m.setSideBSets(0);
        m.setTotalSets(0);
        repository.saveAndFlush(m);
        assign(m, r);
        return response(m);
    }

    @Transactional
    public MatchResponse update(int id, MatchRequest r) {
        Match m = lock(id);
        if (m.getStatus() == Status.COMPLETED || m.getStatus() == Status.WALKOVER || sets.count(Queries.eq("matchId", id)) > 0)
            throw new ApiException(ErrorCode.CONFLICT, "점수가 등록된 경기의 대진은 변경할 수 없습니다.");
        if (!m.getCompetitionId().equals(r.competitionId()))
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "경기 단계는 변경할 수 없습니다.");
        if (r.version() != null && !r.version().equals(m.getVersion()))
            throw new ApiException(ErrorCode.CONFLICT, "다른 사용자가 경기를 수정했습니다.");
        validate(r, id);
        Long currentVersion = m.getVersion();
        mapper.update(r, m);
        m.setVersion(currentVersion);
        participants.deleteAll(participants.findAll(Queries.eq("matchId", id)));
        participants.flush();
        assign(m, r);
        return response(m);
    }

    @Transactional
    public void delete(int id) {
        Match m = lock(id);
        if (m.getNextMatchId() != null || repository.count(Queries.eq("nextMatchId", id)) > 0)
            throw new ApiException(ErrorCode.CONFLICT, "Linked bracket matches cannot be deleted individually.");
        repository.delete(m);
    }

    @Transactional
    public MatchResponse walkover(int id, WinnerSide winner, String reason) {
        Match m = lock(id);
        if (winner == null || winner == WinnerSide.DRAW || !Set.of("WO", "RET", "DSQ").contains(reason))
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        if (advancement.finished(m) || m.getStatus() == Status.CANCELLED)
            throw new ApiException(ErrorCode.CONFLICT, "Match already ended.");
        var lineup = advancement.lineup(id);
        if (lineup.stream().map(MatchParticipant::getSide).distinct().count() != 2)
            throw new ApiException(ErrorCode.CONFLICT, "Both sides must be assigned before a walkover.");
        OffsetDateTime now = OffsetDateTime.now(SEOUL);
        m.setStatus(Status.WALKOVER);
        m.setWinnerSide(winner);
        m.setWalkoverReason(reason);
        m.setCompletedAt(now);
        m.setEndedAt(now);
        advancement.advance(m);
        return response(m);
    }

    @Transactional
    public List<MatchResponse> reorder(int competitionId, OrderRequest request) {
        guard.lock(competitionId);
        List<Long> matchIds = request.matchIds();
        Set<Integer> seen = new HashSet<>();
        List<Match> ordered = new ArrayList<>(matchIds.size());
        for (Long rawId : matchIds) {
            int mid = rawId.intValue();
            if (!seen.add(mid)) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "중복된 경기 ID가 포함되어 있습니다.");
            }
            Match m = repository.findById(mid).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
            if (!Objects.equals(m.getCompetitionId(), competitionId)) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "해당 경기 단계에 속하지 않는 경기입니다: " + mid);
            }
            if (m.getStatus() == Status.IN_PROGRESS || m.getStatus() == Status.COMPLETED || m.getStatus() == Status.WALKOVER) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "진행 중이거나 완료된 경기의 순서는 변경할 수 없습니다: matchId=" + mid);
            }
            ordered.add(m);
        }
        for (int i = 0; i < ordered.size(); i++) {
            ordered.get(i).setMatchOrder(i + 1);
        }
        repository.flush();
        return ordered.stream().map(this::response).toList();
    }

    @Transactional
    public List<MatchResponse> autoSchedule(int competitionId, AutoScheduleRequest request) {
        Competition c = guard.lock(competitionId);
        Tournament t = tournamentRepository.findById(new TournamentId(c.getTournamentYear(), c.getTournamentId()))
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        int courts = request.courtCount() != null ? request.courtCount() : (t.getCourtCount() != null ? t.getCourtCount() : 8);
        if (courts < 1) throw new ApiException(ErrorCode.VALIDATION_ERROR, "경기 탁 수는 1 이상이어야 합니다.");
        int avgMinutes = request.avgMinutes();
        int minRest = request.minRestMinutes() != null ? request.minRestMinutes() : 0;
        boolean autoReferee = Boolean.TRUE.equals(request.autoReferee());

        var allMatches = repository.findAll(Queries.eq("competitionId", competitionId));
        var schedulable = allMatches.stream()
            .filter(m -> m.getStatus() != Status.COMPLETED && m.getStatus() != Status.WALKOVER
                && m.getStatus() != Status.CANCELLED && !"Y".equals(m.getIsBye()))
            .sorted(Comparator
                .comparing(Match::getMatchOrder, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Match::getMatchRound, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Match::getMatchNumber, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparingInt(Match::getMatchId))
            .toList();

        OffsetDateTime[] courtFree = new OffsetDateTime[courts];
        Arrays.fill(courtFree, request.startTime());
        Map<Integer, OffsetDateTime> playerFree = new HashMap<>();

        for (Match m : schedulable) {
            var lineup = advancement.lineup(m.getMatchId());
            OffsetDateTime earliestPlayer = request.startTime();
            for (var p : lineup) {
                OffsetDateTime pf = playerFree.get(p.getUserId());
                if (pf != null && pf.isAfter(earliestPlayer)) {
                    earliestPlayer = pf;
                }
            }
            int chosenCourt = 0;
            OffsetDateTime chosenTime = null;
            for (int ct = 0; ct < courts; ct++) {
                OffsetDateTime candidate = courtFree[ct].isAfter(earliestPlayer) ? courtFree[ct] : earliestPlayer;
                if (chosenTime == null || candidate.isBefore(chosenTime)) {
                    chosenTime = candidate;
                    chosenCourt = ct;
                }
            }
            m.setScheduledAt(chosenTime);
            m.setCourtNumber(chosenCourt + 1);
            if (autoReferee) {
                m.setRefereeName("심판 " + (chosenCourt + 1));
            }
            OffsetDateTime matchEnd = chosenTime.plusMinutes(avgMinutes);
            courtFree[chosenCourt] = matchEnd;
            OffsetDateTime nextPlayerAvail = matchEnd.plusMinutes(minRest);
            for (var p : lineup) {
                playerFree.put(p.getUserId(), nextPlayerAvail);
            }
        }
        repository.flush();
        return schedulable.stream().map(this::response).toList();
    }

    @Transactional
    public List<MatchResponse> batchSchedule(int competitionId, BatchScheduleRequest request) {
        guard.lock(competitionId);
        var allMatches = repository.findAll(Queries.eq("competitionId", competitionId));
        Map<Integer, Match> byId = new HashMap<>();
        for (Match m : allMatches) byId.put(m.getMatchId(), m);

        Set<Integer> seenInBatch = new HashSet<>();
        List<Match> updated = new ArrayList<>();
        for (ScheduleItem item : request.items()) {
            if (!seenInBatch.add(item.matchId())) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "배치 요청에 중복된 matchId가 있습니다: " + item.matchId());
            }
            Match m = byId.get(item.matchId());
            if (m == null) {
                throw new ApiException(ErrorCode.NOT_FOUND, "해당 경기 단계에 경기가 존재하지 않습니다: " + item.matchId());
            }
            m.setScheduledAt(item.scheduledAt());
            m.setCourtNumber(item.courtNumber());
            m.setRefereeName(item.refereeName());
            updated.add(m);
        }

        // Conflict check across all non-cancelled matches in the competition
        Map<String, Integer> courtSlotOwner = new HashMap<>();
        Map<String, Integer> playerSlotOwner = new HashMap<>();
        for (Match m : allMatches) {
            if (m.getStatus() == Status.CANCELLED || m.getScheduledAt() == null) continue;
            long epochSec = m.getScheduledAt().toEpochSecond();
            if (m.getCourtNumber() != null) {
                String courtKey = epochSec + ":" + m.getCourtNumber();
                Integer prev = courtSlotOwner.putIfAbsent(courtKey, m.getMatchId());
                if (prev != null) {
                    throw new ApiException(ErrorCode.CONFLICT,
                        "동시간대 동일 탁에 중복 배정되었습니다. (court=" + m.getCourtNumber() + ", matchIds=" + prev + "," + m.getMatchId() + ")");
                }
            }
            for (var p : advancement.lineup(m.getMatchId())) {
                String playerKey = epochSec + ":" + p.getUserId();
                Integer prev = playerSlotOwner.putIfAbsent(playerKey, m.getMatchId());
                if (prev != null) {
                    throw new ApiException(ErrorCode.CONFLICT,
                        "동시간대 동일 선수가 중복 배정되었습니다. (userId=" + p.getUserId() + ", matchIds=" + prev + "," + m.getMatchId() + ")");
                }
            }
        }

        repository.flush();
        return updated.stream().map(this::response).toList();
    }

    @Transactional
    public MatchResponse changeStatus(int id, StatusChangeRequest request) {
        Match m = lock(id);
        Competition c = competitions.require(m.getCompetitionId());
        Status current = m.getStatus();
        Status target = request.status();
        OffsetDateTime now = OffsetDateTime.now(SEOUL);

        if (target == Status.CALLED) {
            if (current != Status.SCHEDULED && current != Status.CALLED) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "호출(CALLED) 상태는 예정(SCHEDULED) 또는 호출(CALLED) 상태에서만 전이 가능합니다.");
            }
            m.setStatus(Status.CALLED);
            m.setCalledAt(now);
        } else if (target == Status.IN_PROGRESS) {
            if (current != Status.CALLED) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "진행 중(IN_PROGRESS) 상태는 호출(CALLED) 상태에서만 전이 가능합니다.");
            }
            m.setStatus(Status.IN_PROGRESS);
            if (m.getStartedAt() == null) m.setStartedAt(now);
        } else if (target == Status.COMPLETED) {
            if (current != Status.IN_PROGRESS) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "완료(COMPLETED) 상태는 진행 중(IN_PROGRESS) 상태에서만 전이 가능합니다.");
            }
            int setsToWin = resolveSetsToWin(c);
            var matchSets = sets.findAll(Queries.eq("matchId", id), Sort.by("setNumber"));
            int aWins = 0, bWins = 0;
            for (var s : matchSets) {
                if (s.getSideAPoint() > s.getSideBPoint()) aWins++;
                else if (s.getSideBPoint() > s.getSideAPoint()) bWins++;
            }
            boolean hasValidWinner = (m.getWinnerSide() == WinnerSide.SIDE_A || m.getWinnerSide() == WinnerSide.SIDE_B)
                || (aWins == setsToWin || bWins == setsToWin);
            boolean hasValidScore = !matchSets.isEmpty() && (aWins == setsToWin || bWins == setsToWin);
            if (!hasValidWinner || !hasValidScore) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "경기를 완료하려면 유효한 승자 및 세트 스코어가 필요합니다.");
            }
            m.setSideASets(aWins);
            m.setSideBSets(bWins);
            m.setTotalSets(aWins + bWins);
            m.setWinnerSide(aWins > bWins ? WinnerSide.SIDE_A : WinnerSide.SIDE_B);
            m.setStatus(Status.COMPLETED);
            m.setEndedAt(now);
            if (m.getCompletedAt() == null) m.setCompletedAt(now);
            advancement.advance(m);
        } else {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "허용되지 않는 상태 전이입니다: " + current + " -> " + target);
        }

        repository.flush();
        auditLogs.record(
            c.getTournamentYear(), c.getTournamentId(),
            "MATCH_STATUS_CHANGE",
            "match:" + id,
            current != null ? current.name() : null,
            target.name(),
            request.reason()
        );
        return response(m);
    }

    private int resolveSetsToWin(Competition c) {
        return ruleRepository.findById(new TournamentId(c.getTournamentYear(), c.getTournamentId()))
            .map(r -> (r.getBestOf() / 2) + 1)
            .orElse(defaultSetsToWin);
    }
}
