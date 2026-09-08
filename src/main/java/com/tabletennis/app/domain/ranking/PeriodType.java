package com.tabletennis.app.domain.ranking;
import com.tabletennis.app.common.exception.*;
import java.time.YearMonth;
import java.util.Locale;
public enum PeriodType {
    MONTH, QUARTER, YEAR;
    public static PeriodType parse(String value) {
        try { return valueOf(value.toUpperCase(Locale.ROOT)); }
        catch(IllegalArgumentException e) { throw new ApiException(ErrorCode.VALIDATION_ERROR,"groupBy는 month, quarter, year입니다."); }
    }
    public void validateKey(String key) {
        String pattern=switch(this) {
            case MONTH -> "[0-9]{4}-(0[1-9]|1[0-2])";
            case QUARTER -> "[0-9]{4}-Q[1-4]";
            case YEAR -> "[0-9]{4}";
        };
        if(key==null || !key.matches(pattern) || Integer.parseInt(key.substring(0,4))<1900)
            throw new ApiException(ErrorCode.VALIDATION_ERROR,"기간 형식은 YYYY-MM, YYYY-Q1~Q4 또는 YYYY이며 연도는 1900 이상입니다.");
    }
}
