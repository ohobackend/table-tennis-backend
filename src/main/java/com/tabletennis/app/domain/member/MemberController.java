package com.tabletennis.app.domain.member;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.member.dto.MemberBulkRequest;
import com.tabletennis.app.domain.member.dto.MemberBulkResponse;
import com.tabletennis.app.domain.member.dto.MemberRequest;
import com.tabletennis.app.domain.member.dto.MemberResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Tag(name = "Member", description = "회원 및 현장 선수 관리 API")
@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberController {
    private final MemberService service;

    @Operation(summary = "회원 목록 조회 (이름/클럽/부수 검색 및 필터)")
    @GetMapping
    public ApiResponse<List<MemberResponse>> list(
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) String division,
        @RequestParam(required = false) String openDivision,
        @RequestParam(required = false) String gender,
        @RequestParam(required = false) Boolean isLocal,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "50") int size,
        @RequestParam(defaultValue = "name,asc") String sort
    ) {
        return service.list(keyword, division, openDivision, gender, isLocal, page, size, sort);
    }

    @Operation(summary = "회원 단건 조회")
    @GetMapping("/{memberId}")
    public ApiResponse<MemberResponse> get(@PathVariable long memberId) {
        return ApiResponse.ok(service.get(memberId));
    }

    @Operation(summary = "회원 등록")
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MemberResponse> create(@Valid @RequestBody MemberRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    @Operation(summary = "회원 일괄 등록 (최대 500건, 부분 성공 및 중복 정책 SKIP|ALLOW|FAIL 지원)")
    @PostMapping("/bulk")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<MemberBulkResponse> bulkCreate(@Valid @RequestBody MemberBulkRequest request) {
        return ApiResponse.ok(service.bulkCreate(request));
    }

    @Operation(summary = "회원 정보 수정")
    @PutMapping("/{memberId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<MemberResponse> update(
        @PathVariable long memberId,
        @Valid @RequestBody MemberRequest request
    ) {
        return ApiResponse.ok(service.update(memberId, request));
    }

    @Operation(summary = "회원 삭제 (참가 엔트리에 사용 중이면 409 CONFLICT)")
    @DeleteMapping("/{memberId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(@PathVariable long memberId) {
        service.delete(memberId);
        return ApiResponse.ok(null);
    }
}
