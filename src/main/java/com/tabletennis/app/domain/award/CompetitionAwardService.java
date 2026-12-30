package com.tabletennis.app.domain.award;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.common.util.Queries;
import com.tabletennis.app.common.util.Status;
import com.tabletennis.app.common.util.WinnerSide;
import com.tabletennis.app.domain.award.dto.AwardsSaveRequest;
import com.tabletennis.app.domain.award.dto.CompetitionAwardsResponse;
import com.tabletennis.app.domain.competition.Competition;
import com.tabletennis.app.domain.competition.CompetitionGuard;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import com.tabletennis.app.domain.entry.CompetitionEntry;
import com.tabletennis.app.domain.entry.CompetitionEntryRepository;
import com.tabletennis.app.domain.entry.CompetitionEntryService;
import com.tabletennis.app.domain.entry.dto.EntryResponse;
import com.tabletennis.app.domain.match.Match;
import com.tabletennis.app.domain.match.MatchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CompetitionAwardService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final CompetitionAwardRepository awardRepository;
    private final CompetitionRepository competitionRepository;
    private final CompetitionGuard competitionGuard;
    private final CompetitionEntryRepository entryRepository;
    private final CompetitionEntryService entryService;
    private final MatchRepository matchRepository;

    public CompetitionAwardsResponse getAwards(int competitionId) {
        Competition c = competitionRepository.findById(competitionId)
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "종목을 찾을 수 없습니다."));
        List<CompetitionAward> saved = awardRepository.findByCompetitionIdOrderByPlaceAscAwardIdAsc(competitionId);
        if (!saved.isEmpty()
            || Boolean.TRUE.equals(c.getAwardsConfirmed())
            || Boolean.TRUE.equals(c.getAwardsManuallyManaged())) {
            return buildResponse(c, saved, Boolean.TRUE.equals(c.getAwardsConfirmed()));
        }
        List<CompetitionAward> autoAwards = deriveKnockoutAwards(competitionId);
        return buildResponse(c, autoAwards, false);
    }

    @Transactional
    public CompetitionAwardsResponse saveAwards(int competitionId, AwardsSaveRequest request) {
        Competition c = competitionGuard.lock(competitionId);

        List<AwardsSaveRequest.AwardInputItem> items = request.awards();
        if (!items.isEmpty()) {
            Set<Long> drawEntryIds = collectDrawMatchEntryIds(competitionId);
            Set<Long> seenEntries = new HashSet<>();
            for (AwardsSaveRequest.AwardInputItem item : items) {
                if (!seenEntries.add(item.entryId())) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR, "동일 엔트리가 입상자 목록에 중복되었습니다: " + item.entryId());
                }
                CompetitionEntry entry = entryRepository.findById(item.entryId())
                    .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "존재하지 않는 엔트리입니다: " + item.entryId()));
                if (!Objects.equals(entry.getCompetitionId(), competitionId)) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR, "해당 종목에 속하지 않는 엔트리입니다: " + item.entryId());
                }
                if (!Boolean.TRUE.equals(entry.getAttended())) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR, "출석 확인(attended=true)되지 않은 엔트리는 입상자로 지정할 수 없습니다: " + item.entryId());
                }
                if (entry.getGroupId() == null && !drawEntryIds.contains(entry.getEntryId())) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR, "대진표에 편성되지 않은 엔트리는 입상자로 지정할 수 없습니다: " + item.entryId());
                }
            }
        }

        awardRepository.deleteByCompetitionId(competitionId);
        awardRepository.flush();

        OffsetDateTime now = OffsetDateTime.now(SEOUL);
        List<CompetitionAward> created = new ArrayList<>(items.size());
        for (AwardsSaveRequest.AwardInputItem item : items) {
            CompetitionAward award = new CompetitionAward();
            award.setCompetitionId(competitionId);
            award.setPlace(item.place());
            award.setEntryId(item.entryId());
            award.setCreatedAt(now);
            created.add(awardRepository.save(award));
        }
        awardRepository.flush();

        boolean confirmed = request.confirmed() == null || request.confirmed();
        c.setAwardsConfirmed(confirmed);
        c.setAwardsManuallyManaged(true);
        competitionRepository.saveAndFlush(c);

        created.sort(Comparator.comparingInt(CompetitionAward::getPlace).thenComparingLong(CompetitionAward::getAwardId));
        return buildResponse(c, created, confirmed);
    }

    private Set<Long> collectDrawMatchEntryIds(int competitionId) {
        List<Match> matches = matchRepository.findAll(Queries.eq("competitionId", competitionId));
        Set<Long> ids = new HashSet<>();
        for (Match m : matches) {
            if (m.getStatus() == Status.CANCELLED) continue;
            if (m.getSideAEntryId() != null) ids.add(m.getSideAEntryId());
            if (m.getSideBEntryId() != null) ids.add(m.getSideBEntryId());
        }
        return ids;
    }

    private List<CompetitionAward> deriveKnockoutAwards(int competitionId) {
        List<Match> knockoutMatches = matchRepository.findAll(
                Queries.eq("competitionId", competitionId),
                Sort.by(Sort.Direction.ASC, "matchRound", "matchNumber", "matchId")
            ).stream()
            .filter(m -> m.getStatus() != Status.CANCELLED)
            .filter(this::isKnockoutMatch)
            .toList();

        if (knockoutMatches.isEmpty()) {
            return List.of();
        }

        Match thirdPlaceMatch = knockoutMatches.stream()
            .filter(this::isThirdPlaceMatch)
            .findFirst()
            .orElse(null);

        List<Match> mainBracketMatches = knockoutMatches.stream()
            .filter(m -> !isThirdPlaceMatch(m))
            .toList();

        Match finalMatch = findFinalMatch(mainBracketMatches);
        if (finalMatch == null || !isFinishedMatch(finalMatch)) {
            return List.of();
        }

        Long firstPlaceEntryId = resolveWinnerEntryId(finalMatch);
        Long secondPlaceEntryId = resolveLoserEntryId(finalMatch);
        if (firstPlaceEntryId == null) {
            return List.of();
        }

        List<Match> semifinals = findSemifinalMatches(mainBracketMatches, finalMatch);
        if (!semifinals.isEmpty() && !semifinals.stream().allMatch(this::isFinishedMatch)) {
            return List.of();
        }

        List<CompetitionAward> derived = new ArrayList<>();
        Set<Long> addedEntryIds = new HashSet<>();

        addDerivedAward(derived, addedEntryIds, competitionId, 1, firstPlaceEntryId);
        if (secondPlaceEntryId != null) {
            addDerivedAward(derived, addedEntryIds, competitionId, 2, secondPlaceEntryId);
        }

        if (thirdPlaceMatch != null) {
            if (isFinishedMatch(thirdPlaceMatch)) {
                Long thirdWinner = resolveWinnerEntryId(thirdPlaceMatch);
                if (thirdWinner != null) {
                    addDerivedAward(derived, addedEntryIds, competitionId, 3, thirdWinner);
                }
            }
        } else {
            for (Match sf : semifinals) {
                Long sfLoser = resolveLoserEntryId(sf);
                if (sfLoser != null) {
                    addDerivedAward(derived, addedEntryIds, competitionId, 3, sfLoser);
                }
            }
        }

        return derived;
    }

    private void addDerivedAward(
        List<CompetitionAward> target,
        Set<Long> addedEntryIds,
        int competitionId,
        int place,
        Long entryId
    ) {
        if (entryId == null || !addedEntryIds.add(entryId)) {
            return;
        }
        CompetitionAward award = new CompetitionAward();
        award.setCompetitionId(competitionId);
        award.setPlace(place);
        award.setEntryId(entryId);
        target.add(award);
    }

    private boolean isKnockoutMatch(Match m) {
        if (m.getStage() != null) {
            return "KNOCKOUT".equalsIgnoreCase(m.getStage());
        }
        return m.getGroupId() == null;
    }

    private boolean isThirdPlaceMatch(Match m) {
        String label = m.getRoundLabel();
        if (label == null) return false;
        String normalized = label.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        return normalized.contains("3/4")
            || normalized.contains("3·4")
            || normalized.contains("3,4")
            || normalized.contains("3-4")
            || normalized.contains("3위")
            || normalized.contains("3RD")
            || normalized.contains("THIRD");
    }

    private Match findFinalMatch(List<Match> mainBracketMatches) {
        if (mainBracketMatches.isEmpty()) return null;

        List<Match> labeledFinals = mainBracketMatches.stream()
            .filter(m -> {
                String label = m.getRoundLabel();
                if (label == null) return false;
                String norm = label.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
                return (norm.contains("결승") && !norm.contains("준결승"))
                    || norm.equals("FINAL")
                    || norm.equals("FINALS");
            })
            .toList();
        if (labeledFinals.size() == 1) {
            return labeledFinals.get(0);
        }

        List<Match> rootMatches = mainBracketMatches.stream()
            .filter(m -> m.getNextMatchId() == null)
            .toList();
        if (rootMatches.size() == 1) {
            return rootMatches.get(0);
        }

        int maxRound = mainBracketMatches.stream()
            .map(Match::getMatchRound)
            .filter(Objects::nonNull)
            .mapToInt(Integer::intValue)
            .max()
            .orElse(-1);
        if (maxRound < 0) return null;

        List<Match> topRoundMatches = mainBracketMatches.stream()
            .filter(m -> Objects.equals(m.getMatchRound(), maxRound))
            .toList();
        return topRoundMatches.size() == 1 ? topRoundMatches.get(0) : null;
    }

    private List<Match> findSemifinalMatches(List<Match> mainBracketMatches, Match finalMatch) {
        if (finalMatch.getMatchId() != null) {
            List<Match> byNext = mainBracketMatches.stream()
                .filter(m -> Objects.equals(m.getNextMatchId(), finalMatch.getMatchId()))
                .toList();
            if (!byNext.isEmpty()) {
                return byNext;
            }
        }

        List<Match> byLabel = mainBracketMatches.stream()
            .filter(m -> !Objects.equals(m.getMatchId(), finalMatch.getMatchId()))
            .filter(m -> {
                String label = m.getRoundLabel();
                if (label == null) return false;
                String norm = label.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
                return norm.contains("4강")
                    || norm.contains("준결승")
                    || norm.equals("SEMIFINAL")
                    || norm.equals("SEMIFINALS")
                    || norm.equals("SEMI");
            })
            .toList();
        if (!byLabel.isEmpty()) {
            return byLabel;
        }

        if (finalMatch.getMatchRound() != null && finalMatch.getMatchRound() > 1) {
            int sfRound = finalMatch.getMatchRound() - 1;
            return mainBracketMatches.stream()
                .filter(m -> Objects.equals(m.getMatchRound(), sfRound))
                .toList();
        }
        return List.of();
    }

    private boolean isFinishedMatch(Match m) {
        return m.getStatus() == Status.COMPLETED || m.getStatus() == Status.WALKOVER;
    }

    private Long resolveWinnerEntryId(Match m) {
        if (m.getWinnerSide() == WinnerSide.SIDE_A) {
            return m.getSideAEntryId();
        }
        if (m.getWinnerSide() == WinnerSide.SIDE_B) {
            return m.getSideBEntryId();
        }
        return null;
    }

    private Long resolveLoserEntryId(Match m) {
        if (m.getWinnerSide() == WinnerSide.SIDE_A) {
            return m.getSideBEntryId();
        }
        if (m.getWinnerSide() == WinnerSide.SIDE_B) {
            return m.getSideAEntryId();
        }
        return null;
    }

    private CompetitionAwardsResponse buildResponse(Competition c, List<CompetitionAward> awards, boolean confirmed) {
        if (awards.isEmpty()) {
            return new CompetitionAwardsResponse(
                c.getCompetitionId(),
                c.getCompetitionName(),
                confirmed,
                List.of()
            );
        }
        List<Long> entryIds = awards.stream().map(CompetitionAward::getEntryId).toList();
        Map<Long, EntryResponse> entryMap = entryService.toResponses(entryRepository.findAllById(entryIds)).stream()
            .collect(Collectors.toMap(EntryResponse::entryId, e -> e));

        Map<Integer, Long> placeCounts = awards.stream()
            .collect(Collectors.groupingBy(CompetitionAward::getPlace, Collectors.counting()));

        List<CompetitionAwardsResponse.AwardItem> items = awards.stream().map(a -> {
            EntryResponse er = entryMap.get(a.getEntryId());
            String placeLabel = switch (a.getPlace()) {
                case 1 -> "우승";
                case 2 -> "준우승";
                case 3 -> placeCounts.getOrDefault(3, 1L) > 1 ? "공동 3위" : "3위";
                default -> a.getPlace() + "위";
            };
            return new CompetitionAwardsResponse.AwardItem(
                a.getAwardId(),
                a.getPlace(),
                placeLabel,
                a.getEntryId(),
                er != null ? er.displayName() : null,
                er != null ? er.divisionLabel() : null,
                er != null ? er.clubLabel() : null
            );
        }).toList();

        return new CompetitionAwardsResponse(
            c.getCompetitionId(),
            c.getCompetitionName(),
            confirmed,
            items
        );
    }
}
