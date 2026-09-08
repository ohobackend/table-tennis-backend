package com.tabletennis.app.domain.ranking.dto;
import com.fasterxml.jackson.annotation.JsonInclude;
@JsonInclude(JsonInclude.Include.ALWAYS)
public record RankingTitles(WinRateTitle winRateKing,MatchCountTitle mostMatchesKing,ScoreTitle avgScoreKing) {
    public record WinRateTitle(Integer userId,String userName,double winRate) {}
    public record MatchCountTitle(Integer userId,String userName,long matchCount) {}
    public record ScoreTitle(Integer userId,String userName,double avgScore) {}
}
