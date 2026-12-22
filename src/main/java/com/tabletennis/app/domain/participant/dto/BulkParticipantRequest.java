package com.tabletennis.app.domain.participant.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public record BulkParticipantRequest(
    @NotEmpty @Size(max = 1000) List<BulkParticipantItem> participants
) {
    public record BulkParticipantItem(
        Integer userId,
        Integer finalRank,
        @Size(max = 500) String notes,
        @Size(max = 50) String division,
        Boolean isSeed,
        Integer seedNumber,
        String status
    ) {}

    public record Failure(int rowNumber, String reason) {}

    public record BulkParticipantResponse(
        int totalCount,
        int successCount,
        int failureCount,
        List<ParticipantResponse> created,
        List<Failure> failures
    ) {}
}
