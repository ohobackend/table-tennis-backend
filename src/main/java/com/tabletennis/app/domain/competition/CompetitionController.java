package com.tabletennis.app.domain.competition;
import com.tabletennis.app.domain.competition.dto.*;
import com.tabletennis.app.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.List;

@Tag(name = "Competition", description = "대회 종목(경기 단계) 관리 API")
@RestController @RequestMapping("/api/v1") @RequiredArgsConstructor
public class CompetitionController {
    private final CompetitionService service;

    @Operation(summary = "대회별 종목 목록 조회")
    @GetMapping("/tournaments/{year}/{tournamentId}/competitions")
    public ApiResponse<List<Competition>> list(@PathVariable int year,@PathVariable int tournamentId,
        @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="reg_date,asc") String sort) {
        return service.list(year,tournamentId,page,size,sort);
    }

    @Operation(summary = "대회 종목 등록 (criteriaId 전달 시 자동 세팅, 동일 종목명 중복 시 409)")
    @PostMapping("/tournaments/{year}/{tournamentId}/competitions")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public ApiResponse<Competition> create(@PathVariable int year,@PathVariable int tournamentId,@Valid @RequestBody CompetitionRequest r) {
        return ApiResponse.ok(service.create(year,tournamentId,r));
    }

    @Operation(summary = "종목 단건 조회")
    @GetMapping("/competitions/{id}")
    public ApiResponse<Competition> get(@PathVariable int id) {
        return ApiResponse.ok(service.require(id));
    }

    @Operation(summary = "종목 수정")
    @PutMapping("/competitions/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Competition> update(@PathVariable int id,@Valid @RequestBody CompetitionRequest r) {
        return ApiResponse.ok(service.update(id,r));
    }

    @Operation(summary = "종목 삭제")
    @DeleteMapping("/competitions/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(@PathVariable int id) {
        service.delete(id);
        return ApiResponse.ok(null);
    }
}
