package com.tabletennis.app.domain.club.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tabletennis.app.domain.club.Club;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record ClubResponse(
    Long clubId,
    String name,
    String region,
    String representativeName,
    String contact,
    int memberCount,
    LocalDate establishedDate,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt
) {
    public static ClubResponse from(Club c) {
        return new ClubResponse(
            c.getClubId(),
            c.getName(),
            c.getRegion(),
            c.getRepresentativeName(),
            c.getContact(),
            c.getMemberCount() != null ? c.getMemberCount() : 0,
            c.getEstablishedDate(),
            c.getCreatedAt(),
            c.getUpdatedAt()
        );
    }
}
