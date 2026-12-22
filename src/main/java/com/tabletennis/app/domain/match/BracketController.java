package com.tabletennis.app.domain.match;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.common.util.WinnerSide;
import com.tabletennis.app.domain.match.dto.MatchResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Tag(name = "Bracket", description = "대진표 생성/조회 및 부전승/기권 처리 API")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class BracketController {
    private final BracketService brackets;
    private final MatchService matches;

    public record Walkover(@NotNull WinnerSide winnerSide, @NotBlank @Pattern(regexp = "WO|RET|DSQ") String reason) {}

    @Operation(summary = "대진표 조회")
    @GetMapping("/competitions/{id}/bracket")
    public ApiResponse<List<BracketService.Round>> get(@PathVariable int id) {
        return ApiResponse.ok(brackets.get(id));
    }

    @Operation(summary = "대진표 생성/재생성 (리그/토너먼트/조별리그 옵션 지원)")
    @PostMapping("/competitions/{id}/bracket/generate")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<List<BracketService.Round>> generate(
        @PathVariable int id,
        @Valid @RequestBody(required = false) BracketService.Generate request
    ) {
        return ApiResponse.ok(brackets.generate(id, request == null
            ? new BracketService.Generate(null, null, null, null, null, null, null, null) : request));
    }

    @Operation(summary = "경기 기권/부전승(WO/RET/DSQ) 처리")
    @PostMapping("/matches/{id}/walkover")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<MatchResponse> walkover(@PathVariable int id, @Valid @RequestBody Walkover request) {
        return ApiResponse.ok(matches.walkover(id, request.winnerSide(), request.reason()));
    }
}
