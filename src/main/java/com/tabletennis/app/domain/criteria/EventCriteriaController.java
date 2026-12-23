package com.tabletennis.app.domain.criteria;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.criteria.dto.EventCriteriaRequest;
import com.tabletennis.app.domain.criteria.dto.EventCriteriaResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Tag(name = "EventCriteria", description = "종목 및 참가 기준 마스터 API")
@RestController
@RequestMapping("/api/v1/event-criteria")
@RequiredArgsConstructor
public class EventCriteriaController {
    private final EventCriteriaService service;

    @Operation(summary = "종목 기준 목록 조회 (category 생략 시 전체 displayOrder 오름차순 반환)")
    @GetMapping
    public ApiResponse<List<EventCriteriaResponse>> list(@RequestParam(required = false) String category) {
        return ApiResponse.ok(service.list(category));
    }

    @Operation(summary = "종목 기준 단건 조회")
    @GetMapping("/{criteriaId}")
    public ApiResponse<EventCriteriaResponse> get(@PathVariable int criteriaId) {
        return ApiResponse.ok(service.get(criteriaId));
    }

    @Operation(summary = "종목 기준 등록")
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<EventCriteriaResponse> create(@Valid @RequestBody EventCriteriaRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    @Operation(summary = "종목 기준 수정")
    @PutMapping("/{criteriaId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<EventCriteriaResponse> update(
        @PathVariable int criteriaId,
        @Valid @RequestBody EventCriteriaRequest request
    ) {
        return ApiResponse.ok(service.update(criteriaId, request));
    }

    @Operation(summary = "종목 기준 삭제 (대회 종목에서 참조 중이면 409 CONFLICT)")
    @DeleteMapping("/{criteriaId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(@PathVariable int criteriaId) {
        service.delete(criteriaId);
        return ApiResponse.ok(null);
    }
}
