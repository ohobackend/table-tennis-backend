package com.tabletennis.app.domain.match;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.common.util.WinnerSide;

record MatchSetResult(int effectiveBestOf, boolean allowPostMajoritySets, WinnerSide winnerSide) {
    static MatchSetResult validate(int a, int b, int configured, boolean playAllSets, boolean group) {
        long total = (long) a + b;
        if (a < 0 || b < 0 || total < 1 || total > 9) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "총 진행 세트 수는 1~9세트 범위여야 합니다.");
        }
        // A complete long-format result can extend a legacy match, never shorten it.
        int bestOf = total >= 7 ? Math.max(configured, (int) total) : configured;
        if (a == b) {
            if (a != 4 || bestOf != 8 || !group) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "무승부는 예선 8세트 경기(4:4)에서만 허용됩니다.");
            }
            return new MatchSetResult(8, true, WinnerSide.DRAW);
        }
        int required = bestOf / 2 + 1;
        boolean full = total == bestOf && (playAllSets || bestOf >= 7);
        if (!full && (total > bestOf || Math.max(a, b) != required)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                bestOf + "전 " + required + "선승 경기 기준에 맞지 않는 세트 스코어입니다. (" + a + ":" + b + ")");
        }
        return new MatchSetResult(bestOf, full || playAllSets, a > b ? WinnerSide.SIDE_A : WinnerSide.SIDE_B);
    }
}
