package com.tabletennis.app.domain.criteria;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Component
@RequiredArgsConstructor
public class EventCriteriaInitializer implements ApplicationRunner {
    private final EventCriteriaRepository repository;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (repository.count() > 0) {
            return;
        }
        List<EventCriteria> seeds = List.of(
            seed("SINGLES", "개인단식", "남자ACE~3부(오픈)", "M", "OPEN", "ACE ~ 3부", null, null, null, "서울시 대회 ACE~3부 동호인", 1),
            seed("SINGLES", "개인단식", "남자4~5부(오픈)", "M", "OPEN", "4부 ~ 5부", null, null, null, "서울시 대회 4~5부 동호인", 2),
            seed("SINGLES", "개인단식", "남자6부(오픈)", "M", "OPEN", "6부", null, null, null, "서울시 대회 6부 동호인", 3),
            seed("SINGLES", "개인단식", "남자6부(관내)", "M", "LOCAL", "6부", null, null, null, "서울시대회 6부·전마포구대회 6부 참가자 및 7부 입상자, 마포구민만 참가", 4),
            seed("SINGLES", "개인단식", "남자7부(관내)", "M", "LOCAL", "7부", null, null, null, "마포구 대회 7부 동호인, 마포구민만 참가", 5),
            seed("SINGLES", "개인단식", "남자8부(관내)", "M", "LOCAL", "8부", null, null, null, "마포구 대회 8부 동호인, 마포구민만 참가", 6),
            seed("SINGLES", "개인단식", "남자희망부(관내)", "M", "LOCAL", "희망부", null, null, null, "1년 미만 초보 동호인·1회 출전만 가능, 마포구민만 참가", 7),
            seed("SINGLES", "개인단식", "남자실버부(오픈)", "M", "OPEN", "1~7부", null, null, null, "서울시대회 1~7부 통합·1960년 이전 출생, 연령 핸디 적용", 8),
            seed("SINGLES", "개인단식", "여자1~3부(오픈)", "F", "OPEN", "1부 ~ 3부", null, null, null, "서울시 대회 1~3부 동호인", 9),
            seed("SINGLES", "개인단식", "여자4~5부(오픈)", "F", "OPEN", "4부 ~ 5부", null, null, null, "서울시 대회 4~5부 동호인", 10),
            seed("SINGLES", "개인단식", "여자6부(오픈)", "F", "OPEN", "6부", null, null, null, "서울시 대회 6부 동호인", 11),
            seed("SINGLES", "개인단식", "여자6부(관내)", "F", "LOCAL", "6부", null, null, null, "서울시대회 6부·전마포구대회 6부 참가자 및 7부 입상자, 마포구민만 참가", 12),
            seed("SINGLES", "개인단식", "여자7부(관내)", "F", "LOCAL", "7부", null, null, null, "마포구 대회 7부 동호인, 마포구민만 참가", 13),
            seed("SINGLES", "개인단식", "여자8부(관내)", "F", "LOCAL", "8부", null, null, null, "마포구 대회 8부 동호인, 마포구민만 참가", 14),
            seed("SINGLES", "개인단식", "여자희망부(관내)", "F", "LOCAL", "희망부", null, null, null, "1년 미만 초보 동호인·1회 출전만 가능, 마포구민만 참가", 15),
            seed("SINGLES", "개인단식", "여자실버부(오픈)", "F", "OPEN", "1~7부", null, null, null, "서울시대회 1~7부 통합·1960년 이전 출생, 연령 핸디 적용", 16),
            seed("DOUBLES", "개인복식", "남자오픈복식 부수합 5~12(오픈)", "M", "OPEN", "5 ~ 12", 5, 12, 3, "ACE(-1)~6부(6)", 17),
            seed("DOUBLES", "개인복식", "남자 상위부 부수합 10~15(관내)", "M", "LOCAL", "10 ~ 15", 10, 15, 3, "5부~9부", 18),
            seed("DOUBLES", "개인복식", "남자 하위부 부수합 14~18(관내)", "M", "LOCAL", "14 ~ 18", 14, 18, 3, "7부~9부", 19),
            seed("DOUBLES", "개인복식", "여자오픈복식 부수합 5~12(오픈)", "F", "OPEN", "5 ~ 12", 5, 12, 3, "ACE(-1)~6부(6)", 20),
            seed("DOUBLES", "개인복식", "여자 상위부 부수합 10~15(관내)", "F", "LOCAL", "10 ~ 15", 10, 15, 3, "5부~9부", 21),
            seed("DOUBLES", "개인복식", "여자 하위부 부수합 14~18(관내)", "F", "LOCAL", "14 ~ 18", 14, 18, 3, "7부~9부", 22),
            seed("MIXED_DOUBLES", "혼합복식", "혼합복식 부수합 4~12(오픈)", "MIXED", "OPEN", "4 ~ 12", 4, 12, 3, "남+여, ACE(-1), 1~6부", 23),
            seed("MIXED_DOUBLES", "혼합복식", "혼합복식 부수합 10~18(관내)", "MIXED", "LOCAL", "10 ~ 18", 10, 18, 3, "남+여, 4~9부", 24),
            seed("MIXED_DOUBLES", "혼합복식", "실버혼성복식(오픈)", "ANY", "OPEN", "1~7부", null, null, 3, "1960년생 포함 이전 출생, 남+남/남+여/여+여 가능", 25)
        );
        repository.saveAll(seeds);
    }

    private EventCriteria seed(
        String category,
        String categoryLabel,
        String name,
        String gender,
        String regionScope,
        String divisionRange,
        Integer handicapSumMin,
        Integer handicapSumMax,
        Integer maxHandicap,
        String description,
        int displayOrder
    ) {
        EventCriteria e = new EventCriteria();
        e.setCategory(category);
        e.setCategoryLabel(categoryLabel);
        e.setName(name);
        e.setGender(gender);
        e.setRegionScope(regionScope);
        e.setDivisionRange(divisionRange);
        e.setHandicapSumMin(handicapSumMin);
        e.setHandicapSumMax(handicapSumMax);
        e.setMaxHandicap(maxHandicap);
        e.setDescription(description);
        e.setDisplayOrder(displayOrder);
        return e;
    }
}
