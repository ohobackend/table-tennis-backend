package com.tabletennis.app.domain.tournament;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.domain.tournament.dto.TournamentRuleRequest;
import com.tabletennis.app.domain.tournament.dto.TournamentRuleResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TournamentRuleService {
    private static final List<String> DEFAULT_TIE_BREAK = List.of("HEAD_TO_HEAD", "SET_DIFF", "POINT_DIFF", "ADMIN");
    private final TournamentRuleRepository repository;
    private final TournamentService tournaments;

    public TournamentRule findOrDefault(int year, int id) {
        return repository.findById(new TournamentId(year, id)).orElseGet(() -> {
            TournamentRule rule = new TournamentRule();
            rule.setId(new TournamentId(year, id));
            return rule;
        });
    }

    public TournamentRuleResponse get(int year, int id) {
        tournaments.require(year, id);
        return toResponse(findOrDefault(year, id));
    }

    @Transactional
    public TournamentRuleResponse update(int year, int id, TournamentRuleRequest req) {
        tournaments.lock(year, id);
        if (req.bestOf() == null || !Set.of(3, 5, 7, 8, 9).contains(req.bestOf())) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "bestOf는 3, 5, 7, 8, 9 중 하나여야 합니다.");
        }
        TournamentRule rule = repository.findById(new TournamentId(year, id)).orElseGet(() -> {
            TournamentRule created = new TournamentRule();
            created.setId(new TournamentId(year, id));
            return created;
        });
        rule.setBestOf(req.bestOf());
        if (req.targetScore() != null) rule.setTargetScore(req.targetScore());
        if (req.deuceEnabled() != null) rule.setDeuceEnabled(req.deuceEnabled());
        if (req.timeoutCount() != null) rule.setTimeoutCount(req.timeoutCount());
        if (req.winPoints() != null) rule.setWinPoints(req.winPoints());
        if (req.lossPoints() != null) rule.setLossPoints(req.lossPoints());
        if (req.walkoverLossPoints() != null) rule.setWalkoverLossPoints(req.walkoverLossPoints());
        if (req.forfeitLossPoints() != null) rule.setForfeitLossPoints(req.forfeitLossPoints());
        if (req.tieBreakOrder() != null && !req.tieBreakOrder().isEmpty()) {
            rule.setTieBreakOrder(String.join(",", req.tieBreakOrder()));
        }
        if (req.includeWalkoverInStats() != null) rule.setIncludeWalkoverInStats(req.includeWalkoverInStats());
        return toResponse(repository.saveAndFlush(rule));
    }

    @Transactional
    public void copyRule(int sourceYear, int sourceId, int targetYear, int targetId) {
        repository.findById(new TournamentId(sourceYear, sourceId)).ifPresent(src -> {
            TournamentRule copy = new TournamentRule();
            copy.setId(new TournamentId(targetYear, targetId));
            copy.setBestOf(src.getBestOf());
            copy.setTargetScore(src.getTargetScore());
            copy.setDeuceEnabled(src.getDeuceEnabled());
            copy.setTimeoutCount(src.getTimeoutCount());
            copy.setWinPoints(src.getWinPoints());
            copy.setLossPoints(src.getLossPoints());
            copy.setWalkoverLossPoints(src.getWalkoverLossPoints());
            copy.setForfeitLossPoints(src.getForfeitLossPoints());
            copy.setTieBreakOrder(src.getTieBreakOrder());
            copy.setIncludeWalkoverInStats(src.getIncludeWalkoverInStats());
            repository.saveAndFlush(copy);
        });
    }

    private TournamentRuleResponse toResponse(TournamentRule r) {
        List<String> tieBreak = (r.getTieBreakOrder() == null || r.getTieBreakOrder().isBlank())
            ? DEFAULT_TIE_BREAK
            : Arrays.stream(r.getTieBreakOrder().split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        return new TournamentRuleResponse(
            r.getId().getTournamentYear(),
            r.getId().getTournamentId(),
            r.getBestOf(),
            r.getTargetScore(),
            r.getDeuceEnabled(),
            r.getTimeoutCount(),
            r.getWinPoints(),
            r.getLossPoints(),
            r.getWalkoverLossPoints(),
            r.getForfeitLossPoints(),
            tieBreak,
            r.getIncludeWalkoverInStats()
        );
    }
}
