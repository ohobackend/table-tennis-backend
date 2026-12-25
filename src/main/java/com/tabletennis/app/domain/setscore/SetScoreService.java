package com.tabletennis.app.domain.setscore;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.audit.AuditLogService;
import com.tabletennis.app.domain.competition.*;
import com.tabletennis.app.domain.draw.CompetitionDrawService;
import com.tabletennis.app.domain.group.GroupRankingService;
import com.tabletennis.app.domain.match.*;
import com.tabletennis.app.domain.match.dto.MatchResponse;
import com.tabletennis.app.domain.setscore.dto.SetRequests.*;
import com.tabletennis.app.domain.tournament.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SetScoreService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final MatchAdvancementService advancement;
    private final CompetitionDrawService drawService;
    private final SetScoreRepository repository;
    private final MatchService matches;
    private final CompetitionRepository competitions;
    private final TournamentRuleRepository ruleRepository;
    private final GroupRankingService groupRankings;
    private final AuditLogService auditLogs;

    @Value("${match.sets-to-win}")
    private int defaultSetsToWin;

    @jakarta.annotation.PostConstruct
    void validateConfig() {
        if (defaultSetsToWin < 2 || defaultSetsToWin > 5)
            throw new IllegalArgumentException("match.sets-to-win must be between 2 and 5");
    }

    private record RuleConfig(
        int bestOf,

        int targetScore,
        boolean deuceEnabled,
        boolean fullSetAllowed,
        Competition competition
    ) {}

    private RuleConfig resolveRule(Match m) {
        Competition c = competitions.findById(m.getCompetitionId())
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        var optRule = ruleRepository.findById(new TournamentId(c.getTournamentYear(), c.getTournamentId()));
        int bestOf = m.getBestOf() != null ? m.getBestOf()
            : (c.getDrawBestOf() != null ? c.getDrawBestOf()
                : optRule.map(TournamentRule::getBestOf).orElse(defaultSetsToWin * 2 - 1));
        int targetScore = optRule.map(TournamentRule::getTargetScore).orElse(11);
        boolean deuceEnabled = optRule.map(r -> Boolean.TRUE.equals(r.getDeuceEnabled())).orElse(true);
        boolean fullSetAllowed = Boolean.TRUE.equals(c.getDrawPlayAllSets())
            || c.getMatchFormat() == MatchFormat.TEAM
            || "TEAM".equals(c.getEventType())
            || bestOf == 8;
        return new RuleConfig(bestOf, targetScore, deuceEnabled, fullSetAllowed, c);
    }

    public List<SetScore> list(int matchId) {
        matches.require(matchId);
        return scores(matchId);
    }

    private List<SetScore> scores(int matchId) {
        return repository.findAll(Queries.eq("matchId", matchId), Sort.by("setNumber"));
    }

    private void points(int a, int b, RuleConfig rule) {
        int high = Math.max(a, b), low = Math.min(a, b);
        int target = rule.targetScore();
        if (rule.deuceEnabled()) {
            if (!((high == target && low <= target - 2) || (high > target && high - low == 2))) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "세트는 " + target + "점 이상, 2점 차로 종료되어야 합니다.");
            }
        } else {
            if (!(high == target && low < target)) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "듀스 미적용 규칙에서는 정확히 " + target + "점 선취로 종료되어야 합니다.");
            }
        }
    }

    private void editable(Match m) {
        if (m.getStatus() == Status.CANCELLED || m.getStatus() == Status.WALKOVER || "Y".equals(m.getIsBye()))
            throw new ApiException(ErrorCode.CONFLICT, "취소되었거나 기권/부전승 처리된 경기입니다.");
    }

    @Transactional
    public MatchResponse add(int matchId, Batch r) {
        if (r == null || r.sets() == null || r.sets().isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "최소 1개 이상의 세트를 입력해야 합니다.");
        }
        Match m = matches.lock(matchId);
        editable(m);
        if (m.getStatus() == Status.COMPLETED)
            throw new ApiException(ErrorCode.CONFLICT, "완료된 경기에는 세트를 추가할 수 없습니다.");
        RuleConfig rule = resolveRule(m);

        Set<Integer> numbers = new HashSet<>();
        for (var s : scores(matchId)) numbers.add(s.getSetNumber());
        for (Score s : r.sets()) {
            if (s.setNumber() < 1 || s.setNumber() > 9) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "세트 번호는 1~9 범위여야 합니다.");
            }
            if (!numbers.add(s.setNumber()))
                throw new ApiException(ErrorCode.CONFLICT, "이미 등록된 세트 번호입니다.");
            points(s.sideAPoint(), s.sideBPoint(), rule);
            SetScore e = new SetScore();
            e.setMatchId(matchId);
            copy(s, e);
            repository.save(e);
        }
        repository.flush();
        if (m.getStartedAt() == null) m.setStartedAt(OffsetDateTime.now(SEOUL));
        recalculate(m, rule);
        return matches.response(m);
    }

    @Transactional
    public MatchResponse update(int matchId, int setId, Score r, String queryReason) {
        Match m = matches.lock(matchId);
        editable(m);
        SetScore e = repository.findById(setId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (e.getMatchId() != matchId) throw new ApiException(ErrorCode.NOT_FOUND);
        if (!e.getSetNumber().equals(r.setNumber()))
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "세트 번호는 변경할 수 없습니다.");

        boolean wasCompleted = m.getStatus() == Status.COMPLETED;
        String effectiveReason = (r.reason() != null && !r.reason().isBlank()) ? r.reason() : queryReason;
        if (wasCompleted && (effectiveReason == null || effectiveReason.isBlank())) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "완료된 경기 결과 수정 시 사유(reason)가 필요합니다.");
        }

        RuleConfig rule = resolveRule(m);
        points(r.sideAPoint(), r.sideBPoint(), rule);

        String beforeVal = "set=" + e.getSetNumber() + " (" + e.getSideAPoint() + ":" + e.getSideBPoint() + "), winner=" + m.getWinnerSide();
        copy(r, e);
        repository.flush();
        recalculate(m, rule);
        String afterVal = "set=" + e.getSetNumber() + " (" + e.getSideAPoint() + ":" + e.getSideBPoint() + "), winner=" + m.getWinnerSide();

        if (wasCompleted) {
            auditLogs.record(
                rule.competition().getTournamentYear(),
                rule.competition().getTournamentId(),
                "MATCH_SCORE_UPDATE",
                "match:" + matchId + "/set:" + setId,
                beforeVal,
                afterVal,
                effectiveReason
            );
            if (m.getGroupId() != null) {
                groupRankings.recalculate(m.getGroupId());
            }
        }
        return matches.response(m);
    }

    @Transactional
    public MatchResponse finalizeMatch(int matchId) {
        Match m = matches.lock(matchId);
        editable(m);
        recalculate(m, resolveRule(m));
        if (m.getWinnerSide() == null) throw new ApiException(ErrorCode.CONFLICT, "승리 조건을 충족하지 않았습니다.");
        return matches.response(m);
    }

    private void copy(Score r, SetScore e) {
        e.setSetNumber(r.setNumber());
        e.setSideAPoint(r.sideAPoint());
        e.setSideBPoint(r.sideBPoint());
    }

    private void recalculate(Match m, RuleConfig rule) {
        WinnerSide previous = m.getWinnerSide();
        boolean isEntryMatch = m.getSideAEntryId() != null || m.getSideBEntryId() != null;
        if (isEntryMatch) {
            if (m.getSideAEntryId() == null || m.getSideBEntryId() == null) {
                throw new ApiException(ErrorCode.CONFLICT, "Both sides must be assigned before scoring.");
            }
        } else {
            var lineup = advancement.lineup(m.getMatchId());
            if (lineup.stream().map(MatchParticipant::getSide).distinct().count() != 2)
                throw new ApiException(ErrorCode.CONFLICT, "Both sides must be assigned before scoring.");
        }

        List<SetScore> allScores = scores(m.getMatchId());
        if (allScores.size() > 9) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "세트는 최대 9개까지 입력할 수 있습니다.");
        }

        int effectiveBestOf = rule.bestOf();
        if (allScores.size() > effectiveBestOf && allScores.size() >= 7) {
            effectiveBestOf = allScores.size();
            m.setBestOf(effectiveBestOf);
        }
        if (allScores.size() > effectiveBestOf) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "설정된 세트 수를 초과했습니다.");
        }
        boolean allowPostMajority = rule.fullSetAllowed() || allScores.size() >= 7;
        int setsToWin = effectiveBestOf / 2 + 1;
        int a = 0, b = 0, number = 1;
        for (SetScore s : allScores) {
            if (s.getSetNumber() != number++ || (!allowPostMajority && (a == setsToWin || b == setsToWin))) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "세트 순서가 누락되었거나 승부 종료 후 세트가 있습니다.");
            }
            points(s.getSideAPoint(), s.getSideBPoint(), rule);
            if (s.getSideAPoint() > s.getSideBPoint()) a++;
            else b++;
        }

        m.setSideASets(a);
        m.setSideBSets(b);
        m.setTotalSets(a + b);

        boolean fullSetsPlayed = (a + b) == effectiveBestOf;
        boolean earlyClinch = !rule.fullSetAllowed() && effectiveBestOf != 8 && (a >= setsToWin || b >= setsToWin);

        if (fullSetsPlayed || earlyClinch) {
            if (a == b) {
                String resolvedStage = m.getStage() != null ? m.getStage() : (m.getGroupId() != null ? "GROUP" : "KNOCKOUT");
                if (a != 4 || !"GROUP".equals(resolvedStage)) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR, "본선(토너먼트) 경기에서는 무승부(4:4) 결과를 저장할 수 없습니다.");
                }
                m.setWinnerSide(WinnerSide.DRAW);
            } else {
                m.setWinnerSide(a > b ? WinnerSide.SIDE_A : WinnerSide.SIDE_B);
            }
            m.setStatus(Status.COMPLETED);
            OffsetDateTime now = OffsetDateTime.now(SEOUL);
            if (m.getCompletedAt() == null) m.setCompletedAt(now);
            if (m.getEndedAt() == null) m.setEndedAt(now);
        } else {
            m.setWinnerSide(null);
            m.setCompletedAt(null);
            m.setEndedAt(null);
            m.setStatus(a + b == 0 ? Status.SCHEDULED : Status.IN_PROGRESS);
        }

        if (isEntryMatch) {
            if (m.getStatus() == Status.COMPLETED && (m.getWinnerSide() == WinnerSide.SIDE_A || m.getWinnerSide() == WinnerSide.SIDE_B)) {
                Long winningEntryId = m.getWinnerSide() == WinnerSide.SIDE_A ? m.getSideAEntryId() : m.getSideBEntryId();
                drawService.advanceEntryWinner(m, winningEntryId);
            }
        } else {
            advancement.checkResultChange(m, previous);
            if (advancement.finished(m) && m.getWinnerSide() != WinnerSide.DRAW) {
                advancement.advance(m);
            }
        }
    }
}
