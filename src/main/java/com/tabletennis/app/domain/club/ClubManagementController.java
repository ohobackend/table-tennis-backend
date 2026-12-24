package com.tabletennis.app.domain.club;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.club.dto.ClubPatchRequest;
import com.tabletennis.app.domain.club.dto.ClubRequest;
import com.tabletennis.app.domain.club.dto.ClubResponse;
import com.tabletennis.app.domain.club.dto.ClubUploadResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Tag(name = "Club", description = "클럽/동호회/단체 관리 및 CSV 일괄 업로드/내보내기 API")
@RestController
@RequestMapping("/api/v1/clubs")
@RequiredArgsConstructor
public class ClubManagementController {
    private static final MediaType TEXT_CSV_UTF8 = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ClubManagementService service;

    @Operation(summary = "클럽/동호회/단체 목록 조회 (단체명 부분 일치 검색 및 페이징)")
    @GetMapping
    public ApiResponse<List<ClubResponse>> list(
        @RequestParam(required = false) String keyword,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "50") int size,
        @RequestParam(defaultValue = "name,asc") String sort
    ) {
        return service.list(keyword, page, size, sort);
    }

    @Operation(summary = "클럽/동호회/단체 단건 조회")
    @GetMapping("/{clubId}")
    public ApiResponse<ClubResponse> get(@PathVariable long clubId) {
        return ApiResponse.ok(service.get(clubId));
    }

    @Operation(summary = "클럽/동호회/단체 신규 등록 (중복 단체명 시 409 CONFLICT)")
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ClubResponse> create(@Valid @RequestBody ClubRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    @Operation(summary = "클럽/동호회/단체 정보 부분 수정")
    @PatchMapping("/{clubId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<ClubResponse> patch(
        @PathVariable long clubId,
        @Valid @RequestBody ClubPatchRequest request
    ) {
        return ApiResponse.ok(service.patch(clubId, request));
    }

    @Operation(summary = "클럽/동호회/단체 정보 전체 수정")
    @PutMapping("/{clubId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<ClubResponse> update(
        @PathVariable long clubId,
        @Valid @RequestBody ClubRequest request
    ) {
        return ApiResponse.ok(service.update(clubId, request));
    }

    @Operation(summary = "클럽/동호회/단체 삭제")
    @DeleteMapping("/{clubId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(@PathVariable long clubId) {
        service.delete(clubId);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "클럽/동호회/단체 목록 CSV 내보내기 (UTF-8 BOM 포함, 검색 조건 반영)")
    @GetMapping("/export")
    public ResponseEntity<byte[]> exportCsv(
        @RequestParam(required = false) String keyword,
        @RequestParam(defaultValue = "name,asc") String sort
    ) {
        byte[] csv = service.exportCsv(keyword, sort);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(TEXT_CSV_UTF8);
        headers.setContentDisposition(
            ContentDisposition.attachment().filename("clubs.csv", StandardCharsets.UTF_8).build()
        );
        return ResponseEntity.ok().headers(headers).body(csv);
    }

    @Operation(summary = "클럽/동호회/단체 일괄 업로드용 샘플 CSV 양식 다운로드 (UTF-8 BOM 포함)")
    @GetMapping("/template")
    public ResponseEntity<byte[]> downloadTemplate() {
        byte[] csv = service.templateCsv();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(TEXT_CSV_UTF8);
        headers.setContentDisposition(
            ContentDisposition.attachment().filename("clubs_template.csv", StandardCharsets.UTF_8).build()
        );
        return ResponseEntity.ok().headers(headers).body(csv);
    }

    @Operation(summary = "클럽/동호회/단체 CSV 일괄 업로드 (UPSERT|SKIP|FAIL 지원, 성공/실패 건수 및 실패 사유 반환)")
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<ClubUploadResponse> uploadCsv(
        @RequestParam("file") MultipartFile file,
        @RequestParam(defaultValue = "UPSERT") String onDuplicate
    ) {
        return ApiResponse.ok(service.uploadCsv(file, onDuplicate));
    }
}
