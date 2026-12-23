package com.tabletennis.app.domain.award;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.domain.award.dto.AwardsSaveRequest;
import com.tabletennis.app.domain.award.dto.CompetitionAwardsResponse;
import com.tabletennis.app.domain.competition.Competition;
import com.tabletennis.app.domain.competition.CompetitionGuard;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import com.tabletennis.app.domain.entry.CompetitionEntry;
import com.tabletennis.app.domain.entry.CompetitionEntryRepository;
import com.tabletennis.app.domain.entry.CompetitionEntryService;
import com.tabletennis.app.domain.entry.dto.EntryResponse;
import lombok.RequiredArgsConstructor;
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

    public CompetitionAwardsResponse getAwards(int competitionId) {
        Competition c = competitionRepository.findById(competitionId)
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "종목을 찾을 수 없습니다."));
        List<CompetitionAward> saved = awardRepository.findByCompetitionIdOrderByPlaceAscAwardIdAsc(competitionId);
        return buildResponse(c, saved);
    }

    @Transactional
    public CompetitionAwardsResponse saveAwards(int competitionId, AwardsSaveRequest request) {
        Competition c = competitionGuard.lock(competitionId);

        Set<Long> seenEntries = new HashSet<>();
        for (AwardsSaveRequest.AwardInputItem item : request.awards()) {
            if (!seenEntries.add(item.entryId())) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "동일 엔트리가 입상자 목록에 중복되었습니다: " + item.entryId());
            }
            CompetitionEntry entry = entryRepository.findById(item.entryId())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "존재하지 않는 엔트리입니다: " + item.entryId()));
            if (!Objects.equals(entry.getCompetitionId(), competitionId)) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "해당 종목에 속하지 않는 엔트리입니다: " + item.entryId());
            }
        }

        awardRepository.deleteByCompetitionId(competitionId);
        awardRepository.flush();

        OffsetDateTime now = OffsetDateTime.now(SEOUL);
        List<CompetitionAward> created = new ArrayList<>(request.awards().size());
        for (AwardsSaveRequest.AwardInputItem item : request.awards()) {
            CompetitionAward award = new CompetitionAward();
            award.setCompetitionId(competitionId);
            award.setPlace(item.place());
            award.setEntryId(item.entryId());
            award.setCreatedAt(now);
            created.add(awardRepository.save(award));
        }
        awardRepository.flush();

        c.setAwardsConfirmed(request.confirmed() == null || request.confirmed());
        competitionRepository.saveAndFlush(c);

        created.sort(Comparator.comparingInt(CompetitionAward::getPlace).thenComparingLong(CompetitionAward::getAwardId));
        return buildResponse(c, created);
    }

    private CompetitionAwardsResponse buildResponse(Competition c, List<CompetitionAward> awards) {
        if (awards.isEmpty()) {
            return new CompetitionAwardsResponse(
                c.getCompetitionId(),
                c.getCompetitionName(),
                Boolean.TRUE.equals(c.getAwardsConfirmed()),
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
            Boolean.TRUE.equals(c.getAwardsConfirmed()),
            items
        );
    }
}
