package com.tabletennis.app.domain.member.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tabletennis.app.domain.member.Member;
import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record MemberResponse(
    Long memberId,
    String name,
    String gender,
    String division,
    String openDivision,
    String clubName,
    Integer birthYear,
    boolean isLocal,
    boolean isHopeEligible,
    String notes,
    Integer userId,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt
) {
    public static MemberResponse from(Member m) {
        return new MemberResponse(
            m.getMemberId(),
            m.getName(),
            m.getGender(),
            m.getDivision(),
            m.getOpenDivision(),
            m.getClubName(),
            m.getBirthYear(),
            Boolean.TRUE.equals(m.getIsLocal()),
            Boolean.TRUE.equals(m.getIsHopeEligible()),
            m.getNotes(),
            m.getUserId(),
            m.getCreatedAt(),
            m.getUpdatedAt()
        );
    }
}
