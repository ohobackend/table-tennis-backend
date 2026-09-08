package com.tabletennis.app.domain.ranking;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
@Component @RequiredArgsConstructor @Slf4j
public class SeasonStatScheduler {
    private final SeasonStatService service;
    @Scheduled(cron="${season-stat.cron:0 0 0 * * *}",zone="Asia/Seoul")
    public void aggregateDaily() {
        if(service.rebuild()) log.info("Season statistics rebuilt");
        else log.info("Season statistics rebuild skipped: another instance is running");
    }
}
