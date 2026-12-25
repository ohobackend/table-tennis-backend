package com.tabletennis.app.domain.match;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.competition.Competition;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import com.tabletennis.app.domain.draw.CompetitionDrawService;
import com.tabletennis.app.domain.group.Group;
import com.tabletennis.app.domain.group.GroupRepository;
import com.tabletennis.app.domain.match.dto.MatchResponse;
import com.tabletennis.app.domain.match.dto.MatchResultRequest;
import com.tabletennis.app.domain.setscore.SetScore;
import com.tabletennis.app.domain.setscore.SetScoreRepository;
import com.tabletennis.app.domain.standings.CompetitionStandingsService;
import com.tabletennis.app.domain.standings.dto.StandingsResponse;
import com.tabletennis.app.domain.tournament.TournamentId;
import com.tabletennis.app.domain.tournament.TournamentRuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;

@Service
@RequiredArgsConstructor
public class MatchResultService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final MatchService matchService;
    private final MatchRepository matchRepository;
    private final SetScoreRepository setScoreRepository;
    private final MatchAdvancementService advancementService;
    private final CompetitionRepository competitionRepository;
    private final TournamentRuleRepository ruleRepository;
    private final GroupRepository groupRepository;
    private final CompetitionStandingsService standingsService;
    private final CompetitionDrawService drawService;

    @Value("${match.sets-to-win}")
    private int defaultSetsToWin;

    @Transactional
    public MatchResponse saveResult(int matchId, MatchResultRequest request) {
        Match m = matchService.lock(matchId);
        if (m.getStatus() == Status.CANCELLED || "Y".equals(m.getIsBye())) {
            throw new ApiException(ErrorCode.CONFLICT, "취소되었거나 부전승 처리된 경기는 결과를 입력할 수 없습니다.");
        }

        Competition c = competitionRepository.findById(m.getCompetitionId())
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));

        boolean isEntryMatch = m.getSideAEntryId() != null || m.getSideBEntryId() != null;
        if (isEntryMatch) {
            if (m.getSideAEntryId() == null || m.getSideBEntryId() == null) {
                throw new ApiException(ErrorCode.CONFLICT, "양쪽 대진 참가 엔트리가 모두 확정된 후 결과를 입력할 수 있습니다.");
            }
        } else {
            var lineup = advancementService.lineup(matchId);
            if (lineup.stream().map(MatchParticipant::getSide).distinct().count() != 2) {
                throw new ApiException(ErrorCode.CONFLICT, "양쪽 대진 참가자가 모두 배정된 후 결과를 입력할 수 있습니다.");
            }
        }

        int configuredBestOf = m.getBestOf() != null ? m.getBestOf()
            : (c.getDrawBestOf() != null ? c.getDrawBestOf()
                : ruleRepository.findById(new TournamentId(c.getTournamentYear(), c.getTournamentId()))
                    .map(r -> r.getBestOf())
                    .orElse(defaultSetsToWin * 2 - 1));
        boolean playAllSets = Boolean.TRUE.equals(c.getDrawPlayAllSets())
            || c.getMatchFormat() == MatchFormat.TEAM
            || "TEAM".equals(c.getEventType());
        String resolvedStage = m.getStage() != null ? m.getStage() : (m.getGroupId() != null ? "GROUP" : "KNOCKOUT");
        boolean isGroupStage = "GROUP".equals(resolvedStage);

        if (request.sideASets() == null || request.sideBSets() == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "sideASets와 sideBSets는 필수입니다.");
        }
        int aSets = request.sideASets();
        int bSets = request.sideBSets();
        MatchSetResult format = MatchSetResult.validate(aSets, bSets, configuredBestOf, playAllSets, isGroupStage);
        int effectiveSetsToWin = (format.effectiveBestOf() / 2) + 1;

        int targetScore = 11;
        boolean deuceEnabled = true;
        var optRule = ruleRepository.findById(new TournamentId(c.getTournamentYear(), c.getTournamentId()));
        if (optRule.isPresent()) {
            targetScore = optRule.get().getTargetScore();
            deuceEnabled = Boolean.TRUE.equals(optRule.get().getDeuceEnabled());
        }

        // Remove previous set scores if any
        List<SetScore> existingSets = setScoreRepository.findAll(Queries.eq("matchId", matchId));
        if (!existingSets.isEmpty()) {
            setScoreRepository.deleteAll(existingSets);
            setScoreRepository.flush();
        }

        List<MatchResultRequest.SetPointItem> inputSets = request.sets();
        if (inputSets != null && !inputSets.isEmpty()) {
            if (inputSets.size() != aSets + bSets) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "세트 점수 개수(" + inputSets.size() + ")가 세트 승수 합계(" + (aSets + bSets) + ")와 일치하지 않습니다.");
            }
            List<MatchResultRequest.SetPointItem> sortedSets = new ArrayList<>(inputSets);
            sortedSets.sort(Comparator.comparingInt(MatchResultRequest.SetPointItem::setNumber));
            int countedA = 0;
            int countedB = 0;
            for (int i = 0; i < sortedSets.size(); i++) {
                MatchResultRequest.SetPointItem item = sortedSets.get(i);
                if (item.setNumber() != i + 1) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR, "세트 번호는 1번부터 연속으로 입력되어야 합니다.");
                }
                if (!format.allowPostMajoritySets() && (countedA == effectiveSetsToWin || countedB == effectiveSetsToWin)) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR, "이미 승부가 결정된 이후의 세트가 포함되어 있습니다.");
                }
                validateSetPoints(item.sideAPoint(), item.sideBPoint(), targetScore, deuceEnabled);
                if (item.sideAPoint() > item.sideBPoint()) countedA++;
                else countedB++;
            }
            if (countedA != aSets || countedB != bSets) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "세트별 점수 승패 결과(" + countedA + ":" + countedB + ")가 세트 승수(" + aSets + ":" + bSets + ")와 일치하지 않습니다.");
            }
            for (MatchResultRequest.SetPointItem item : sortedSets) {
                SetScore entity = new SetScore();
                entity.setMatchId(matchId);
                entity.setSetNumber(item.setNumber());
                entity.setSideAPoint(item.sideAPoint());
                entity.setSideBPoint(item.sideBPoint());
                setScoreRepository.save(entity);
            }
            setScoreRepository.flush();
        }

        WinnerSide previousWinner = m.getWinnerSide();
        WinnerSide newWinner = format.winnerSide();
        OffsetDateTime now = OffsetDateTime.now(SEOUL);

        if (m.getBestOf() == null || m.getBestOf() != format.effectiveBestOf()) {
            m.setBestOf(format.effectiveBestOf());
        }
        m.setSideASets(aSets);
        m.setSideBSets(bSets);
        m.setTotalSets(aSets + bSets);
        m.setWinnerSide(newWinner);
        m.setStatus(Status.COMPLETED);
        m.setWalkoverReason(null);
        if (m.getStartedAt() == null) m.setStartedAt(now);
        m.setCompletedAt(now);
        m.setEndedAt(now);
        matchRepository.saveAndFlush(m);

        if (isEntryMatch) {
            if (newWinner == WinnerSide.SIDE_A || newWinner == WinnerSide.SIDE_B) {
                Long winningEntryId = newWinner == WinnerSide.SIDE_A ? m.getSideAEntryId() : m.getSideBEntryId();
                drawService.advanceEntryWinner(m, winningEntryId);
            }
            if (isGroupStage && "GROUP_THEN_KNOCKOUT".equals(c.getDrawFormat())) {
                tryPopulateKnockoutFromCompletedGroups(c);
            }
        } else {
            advancementService.checkResultChange(m, previousWinner);
            if (newWinner != WinnerSide.DRAW) {
                advancementService.advance(m);
            }
        }

        updateCompetitionStatus(c);
        return matchService.response(m);
    }

    private void validateSetPoints(int a, int b, int targetScore, boolean deuceEnabled) {
        int high = Math.max(a, b);
        int low = Math.min(a, b);
        if (deuceEnabled) {
            if (!((high == targetScore && low >= 0 && low <= targetScore - 2) || (high > targetScore && high - low == 2))) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "세트 점수는 " + targetScore + "점 선취(10:10 이후 듀스 2점 차) 규칙을 만족해야 합니다. (" + a + ":" + b + ")");
            }
        } else {
            if (!(high == targetScore && low >= 0 && low < targetScore)) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "듀스 미적용 규칙에서는 정확히 " + targetScore + "점 선취로 종료되어야 합니다.");
            }
        }
    }

    private void tryPopulateKnockoutFromCompletedGroups(Competition c) {
        int cid = c.getCompetitionId();
        List<Match> allMatches = matchRepository.findAll(Queries.eq("competitionId", cid),
            Sort.by(Sort.Direction.ASC, "matchRound", "matchNumber", "matchId"));
        List<Match> groupMatches = allMatches.stream()
            .filter(m -> "GROUP".equals(m.getStage()) || m.getGroupId() != null)
            .filter(m -> m.getStatus() != Status.CANCELLED)
            .toList();
        if (groupMatches.isEmpty() || groupMatches.stream().anyMatch(m -> m.getStatus() != Status.COMPLETED && m.getStatus() != Status.WALKOVER)) {
            return;
        }

        List<Match> knockoutMatches = allMatches.stream()
            .filter(m -> "KNOCKOUT".equals(m.getStage()) && m.getGroupId() == null)
            .toList();
        if (knockoutMatches.isEmpty()) return;

        boolean anyKnockoutPlayed = knockoutMatches.stream()
            .anyMatch(m -> !"Y".equals(m.getIsBye()) && m.getStatus() != Status.SCHEDULED);
        if (anyKnockoutPlayed) return;

        int qualifyPerGroup = c.getDrawQualifyPerGroup() != null ? c.getDrawQualifyPerGroup() : 2;
        List<Group> groups = groupRepository.findAll(Queries.eq("competitionId", cid), Sort.by(Sort.Direction.ASC, "groupId"));
        List<StandingsResponse.GroupStanding> groupStandings = groups.stream()
            .map(standingsService::computeGroupStanding)
            .toList();

        for (StandingsResponse.GroupStanding gs : groupStandings) {
            if (gs.rows().size() > qualifyPerGroup) {
                int cutRank = gs.rows().get(qualifyPerGroup - 1).rank();
                int nextRank = gs.rows().get(qualifyPerGroup).rank();
                if (cutRank == nextRank) return;
            }
        }

        List<Long> orderedSeeds = new ArrayList<>();
        int gCount = groupStandings.size();
        for (int placeIdx = 0; placeIdx < qualifyPerGroup; placeIdx++) {
            for (int gIdx = 0; gIdx < gCount; gIdx++) {
                int idx = (placeIdx % 2 == 1 && gCount % 2 == 1 && gCount > 1) ? (gIdx + 1) % gCount : gIdx;
                var rows = groupStandings.get(idx).rows();
                if (placeIdx < rows.size()) {
                    orderedSeeds.add(rows.get(placeIdx).entryId());
                }
            }
        }
        if (orderedSeeds.size() < 2) return;

        for (Match km : knockoutMatches) {
            km.setSideAEntryId(null);
            km.setSideBEntryId(null);
            km.setIsBye("N");
            km.setStatus(Status.SCHEDULED);
            km.setWinnerSide(null);
            km.setCompletedAt(null);
            km.setEndedAt(null);
        }
        matchRepository.flush();

        int minRound = knockoutMatches.stream().mapToInt(m -> m.getMatchRound() != null ? m.getMatchRound() : 1).min().orElse(1);
        List<Match> roundOne = knockoutMatches.stream()
            .filter(m -> Objects.equals(m.getMatchRound(), minRound))
            .sorted(Comparator.comparing(Match::getMatchNumber, Comparator.nullsLast(Comparator.naturalOrder())).thenComparingInt(Match::getMatchId))
            .toList();
        int bracketSize = roundOne.size() * 2;
        drawService.seedKnockoutRoundOne(roundOne, bracketSize, orderedSeeds);
    }

    private void updateCompetitionStatus(Competition c) {
        List<Match> activeMatches = matchRepository.findAll(Queries.eq("competitionId", c.getCompetitionId())).stream()
            .filter(m -> m.getStatus() != Status.CANCELLED)
            .toList();
        if (activeMatches.isEmpty()) return;
        long done = activeMatches.stream()
            .filter(m -> m.getStatus() == Status.COMPLETED || m.getStatus() == Status.WALKOVER)
            .count();
        if (done == activeMatches.size()) {
            c.setStatus(Status.COMPLETED);
        } else if (done > 0) {
            c.setStatus(Status.IN_PROGRESS);
        }
        competitionRepository.saveAndFlush(c);
    }
}
