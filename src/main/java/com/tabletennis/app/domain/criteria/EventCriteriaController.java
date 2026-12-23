package com.tabletennis.app.domain.criteria;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.criteria.dto.EventCriteriaResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Tag(name = "EventCriteria", description = "종목 및 참가 기준 마스터 API (표준 25종)")
@RestController
@RequestMapping("/api/v1/event-criteria")
@RequiredArgsConstructor
public class EventCriteriaController {
    private final EventCriteriaService service;

    @Operation(summary = "종목 기준 목록 조회 (category 생략 시 전체 25종 displayOrder 오름차순 반환)")
    @GetMapping
    public ApiResponse<List<EventCriteriaResponse>> list(@RequestParam(required = false) String category) {
        return ApiResponse.ok(service.list(category));
    }

    @Operation(summary = "종목 기준 단건 조회")
    @GetMapping("/{criteriaId}")
    public ApiResponse<EventCriteriaResponse> get(@PathVariable int criteriaId) {
        return ApiResponse.ok(service.get(criteriaId));
    }
}
