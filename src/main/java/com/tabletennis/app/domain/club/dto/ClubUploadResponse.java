package com.tabletennis.app.domain.club.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record ClubUploadResponse(
    int totalCount,
    int successCount,
    int createdCount,
    int updatedCount,
    int skippedCount,
    int failedCount,
    List<ClubUploadError> errors
) {
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ClubUploadError(
        int rowNumber,
        String clubName,
        String message
    ) {}
}
