package com.tabletennis.app.domain.tournament;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.common.util.Status;
import com.tabletennis.app.domain.tournament.dto.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;

@Tag(name = "Tournament", description = "대회 관리 API")
@RestController
@RequestMapping("/api/v1/tournaments")
@RequiredArgsConstructor
public class TournamentController {
    private final TournamentService service;

    @Operation(summary = "대회 목록 조회 (상태, 기간, 키워드 필터 및 진행률 포함)")
    @GetMapping
    public ApiResponse<List<TournamentResponse>> list(
        @RequestParam(defaultValue = "1") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "reg_date,desc") String sort,
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) Status status,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate
    ) {
        return service.list(page, size, sort, keyword, status, fromDate, toDate);
    }

    @Operation(summary = "대회 상세 조회")
    @GetMapping("/{year}/{id}")
    public ApiResponse<TournamentResponse> get(@PathVariable int year, @PathVariable int id) {
        return ApiResponse.ok(service.get(year, id));
    }

    @Operation(summary = "대시보드 대회 운영 요약 조회")
    @GetMapping("/{year}/{id}/summary")
    public ApiResponse<TournamentSummaryResponse> summary(@PathVariable int year, @PathVariable int id) {
        return ApiResponse.ok(service.summary(year, id));
    }

    @Operation(summary = "대회 생성")
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TournamentResponse> create(@Valid @RequestBody TournamentRequest r) {
        return ApiResponse.ok(service.create(r));
    }

    @Operation(summary = "대회 수정")
    @PutMapping("/{year}/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<TournamentResponse> update(@PathVariable int year, @PathVariable int id, @Valid @RequestBody TournamentRequest r) {
        return ApiResponse.ok(service.update(year, id, r));
    }

    @Operation(summary = "대회 복제 (기본정보 및 경기 규칙 포함)")
    @PostMapping("/{year}/{id}/copy")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TournamentResponse> copy(@PathVariable int year, @PathVariable int id) {
        return ApiResponse.ok(service.copy(year, id));
    }

    @Operation(summary = "대회 삭제 (진행 중인 대회 삭제 불가)")
    @DeleteMapping("/{year}/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(@PathVariable int year, @PathVariable int id) {
        service.delete(year, id);
        return ApiResponse.ok(null);
    }
}
