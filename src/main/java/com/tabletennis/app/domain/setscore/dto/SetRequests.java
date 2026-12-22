package com.tabletennis.app.domain.setscore.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public final class SetRequests {
    public record Score(
        @NotNull @Min(1) @Max(7) Integer setNumber,
        @NotNull @Min(0) @Max(1000) Integer sideAPoint,
        @NotNull @Min(0) @Max(1000) Integer sideBPoint,
        @Size(max = 500) String reason
    ) {}

    public record Batch(
        @NotEmpty @Size(max = 7) List<@NotNull @Valid Score> sets
    ) {}
}
