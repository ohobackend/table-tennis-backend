package com.tabletennis.app.domain.club;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.common.util.CsvUtils;
import com.tabletennis.app.common.util.Queries;
import com.tabletennis.app.domain.club.dto.ClubPatchRequest;
import com.tabletennis.app.domain.club.dto.ClubRequest;
import com.tabletennis.app.domain.club.dto.ClubResponse;
import com.tabletennis.app.domain.club.dto.ClubUploadResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClubManagementService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Set<String> ALLOWED_SORTS = Set.of(
        "clubId", "name", "region", "representativeName", "memberCount", "establishedDate", "createdAt", "updatedAt"
    );
    private static final List<String> CSV_HEADERS = List.of(
        "클럽/동호회/단체", "지역", "회장/대표", "연락처", "인원", "설립일자"
    );
    private static final List<List<String>> TEMPLATE_SAMPLE_ROWS = List.of(
        List.of("마포탁구클럽", "서울 마포구", "홍길동", "010-1234-5678", "35", "2020-03-15"),
        List.of("강남스매시동호회", "서울 강남구", "김철수", "010-9876-5432", "20", "2022-05-01")
    );
    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("yyyy.M.d"),
        DateTimeFormatter.ofPattern("yyyy/M/d"),
        DateTimeFormatter.ofPattern("yyyy-M-d")
    );

    private final ClubRepository repository;

    public Club require(long clubId) {
        return repository.findById(clubId)
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "해당 클럽/동호회/단체를 찾을 수 없습니다."));
    }

    public ApiResponse<List<ClubResponse>> list(String keyword, int page, int size, String sort) {
        Specification<Club> spec = Queries.search(keyword, "name");
        var pageable = Queries.zeroBasedPage(page, size, sort, "name", ALLOWED_SORTS);
        var result = repository.findAll(spec, pageable);
        return ApiResponse.page(result.map(ClubResponse::from).getContent(), page, size, result.getTotalElements());
    }

    public ClubResponse get(long clubId) {
        return ClubResponse.from(require(clubId));
    }

    @Transactional
    public ClubResponse create(ClubRequest r) {
        String trimmedName = r.name().trim();
        if (repository.existsByName(trimmedName)) {
            throw new ApiException(ErrorCode.CONFLICT, "이미 등록된 클럽/동호회/단체명입니다.");
        }
        OffsetDateTime now = OffsetDateTime.now(SEOUL);
        Club c = new Club();
        c.setName(trimmedName);
        c.setRegion(normalizeNullable(r.region()));
        c.setRepresentativeName(normalizeNullable(r.representativeName()));
        c.setContact(normalizeNullable(r.contact()));
        c.setMemberCount(r.memberCount() != null ? r.memberCount() : 0);
        c.setEstablishedDate(r.establishedDate());
        c.setCreatedAt(now);
        c.setUpdatedAt(now);
        return ClubResponse.from(repository.saveAndFlush(c));
    }

    @Transactional
    public ClubResponse update(long clubId, ClubRequest r) {
        Club c = require(clubId);
        String trimmedName = r.name().trim();
        if (repository.existsByNameAndClubIdNot(trimmedName, clubId)) {
            throw new ApiException(ErrorCode.CONFLICT, "이미 등록된 클럽/동호회/단체명입니다.");
        }
        c.setName(trimmedName);
        c.setRegion(normalizeNullable(r.region()));
        c.setRepresentativeName(normalizeNullable(r.representativeName()));
        c.setContact(normalizeNullable(r.contact()));
        c.setMemberCount(r.memberCount() != null ? r.memberCount() : 0);
        c.setEstablishedDate(r.establishedDate());
        c.setUpdatedAt(OffsetDateTime.now(SEOUL));
        return ClubResponse.from(repository.saveAndFlush(c));
    }

    @Transactional
    public ClubResponse patch(long clubId, ClubPatchRequest r) {
        Club c = require(clubId);
        if (r.name() != null) {
            String trimmedName = r.name().trim();
            if (trimmedName.isEmpty()) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "클럽/동호회/단체명은 비워둘 수 없습니다.");
            }
            if (repository.existsByNameAndClubIdNot(trimmedName, clubId)) {
                throw new ApiException(ErrorCode.CONFLICT, "이미 등록된 클럽/동호회/단체명입니다.");
            }
            c.setName(trimmedName);
        }
        if (r.region() != null) {
            c.setRegion(normalizeNullable(r.region()));
        }
        if (r.representativeName() != null) {
            c.setRepresentativeName(normalizeNullable(r.representativeName()));
        }
        if (r.contact() != null) {
            c.setContact(normalizeNullable(r.contact()));
        }
        if (r.memberCount() != null) {
            c.setMemberCount(r.memberCount());
        }
        if (r.establishedDate() != null) {
            c.setEstablishedDate(r.establishedDate());
        }
        c.setUpdatedAt(OffsetDateTime.now(SEOUL));
        return ClubResponse.from(repository.saveAndFlush(c));
    }

    @Transactional
    public void delete(long clubId) {
        Club c = require(clubId);
        repository.delete(c);
        repository.flush();
    }

    public byte[] exportCsv(String keyword, String sort) {
        Specification<Club> spec = Queries.search(keyword, "name");
        Sort resolvedSort = Queries.parseSort(sort, "name", ALLOWED_SORTS);
        List<Club> clubs = repository.findAll(spec, resolvedSort);
        List<List<String>> rows = new ArrayList<>(clubs.size());
        for (Club c : clubs) {
            rows.add(List.of(
                c.getName(),
                c.getRegion() != null ? c.getRegion() : "",
                c.getRepresentativeName() != null ? c.getRepresentativeName() : "",
                c.getContact() != null ? c.getContact() : "",
                String.valueOf(c.getMemberCount() != null ? c.getMemberCount() : 0),
                c.getEstablishedDate() != null ? c.getEstablishedDate().toString() : ""
            ));
        }
        return CsvUtils.toCsvBytesWithBom(CSV_HEADERS, rows);
    }

    public byte[] templateCsv() {
        return CsvUtils.toCsvBytesWithBom(CSV_HEADERS, TEMPLATE_SAMPLE_ROWS);
    }

    @Transactional
    public ClubUploadResponse uploadCsv(MultipartFile file, String onDuplicate) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "업로드할 CSV 파일이 비어 있습니다.");
        }
        String policy = (onDuplicate == null || onDuplicate.isBlank())
            ? "UPSERT"
            : onDuplicate.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("UPSERT", "SKIP", "FAIL").contains(policy)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "onDuplicate 파라미터는 UPSERT, SKIP, FAIL 중 하나여야 합니다.");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "업로드 파일을 읽을 수 없습니다.");
        }
        if (CsvUtils.isExcelBinary(bytes)) {
            throw new ApiException(
                ErrorCode.VALIDATION_ERROR,
                "현재 CSV(.csv) 파일 형식만 지원합니다. 엑셀에서 'CSV UTF-8(쉼표로 분리)'로 저장 후 업로드해 주세요."
            );
        }

        String decoded = CsvUtils.decode(bytes);
        List<CsvUtils.CsvRow> parsedRows = CsvUtils.parse(decoded);
        if (parsedRows.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "CSV 파일에 데이터가 없습니다.");
        }

        CsvUtils.CsvRow headerRow = parsedRows.get(0);
        ColumnIndex cols = resolveHeaderIndices(headerRow.cells());
        if (cols.nameIdx < 0) {
            throw new ApiException(
                ErrorCode.VALIDATION_ERROR,
                "필수 헤더 '클럽/동호회/단체'가 누락되었습니다. 양식 파일을 확인해 주세요."
            );
        }

        Map<String, Club> existingByName = new HashMap<>();
        for (Club existing : repository.findAll()) {
            existingByName.put(existing.getName(), existing);
        }

        OffsetDateTime now = OffsetDateTime.now(SEOUL);
        int totalCount = 0;
        int createdCount = 0;
        int updatedCount = 0;
        int skippedCount = 0;
        List<ClubUploadResponse.ClubUploadError> errors = new ArrayList<>();

        for (int i = 1; i < parsedRows.size(); i++) {
            CsvUtils.CsvRow row = parsedRows.get(i);
            if (row.isBlank()) {
                continue;
            }
            totalCount++;

            String rawName = cellAt(row.cells(), cols.nameIdx);
            String name = rawName != null ? rawName.trim() : "";
            String region = normalizeNullable(cellAt(row.cells(), cols.regionIdx));
            String representativeName = normalizeNullable(cellAt(row.cells(), cols.representativeIdx));
            String contact = normalizeNullable(cellAt(row.cells(), cols.contactIdx));
            String rawMemberCount = cellAt(row.cells(), cols.memberCountIdx);
            String rawEstablishedDate = cellAt(row.cells(), cols.establishedDateIdx);

            List<String> rowErrors = new ArrayList<>();
            if (name.isEmpty()) {
                rowErrors.add("클럽/동호회/단체명은 필수입니다.");
            } else if (name.length() > 100) {
                rowErrors.add("클럽/동호회/단체명은 최대 100자입니다.");
            }
            if (region != null && region.length() > 100) {
                rowErrors.add("지역은 최대 100자입니다.");
            }
            if (representativeName != null && representativeName.length() > 50) {
                rowErrors.add("회장/대표명은 최대 50자입니다.");
            }
            if (contact != null && contact.length() > 50) {
                rowErrors.add("연락처는 최대 50자입니다.");
            }

            Integer memberCount = 0;
            if (rawMemberCount != null && !rawMemberCount.trim().isEmpty()) {
                String cleanedCount = rawMemberCount.trim().replace(",", "");
                if (cleanedCount.endsWith("명")) {
                    cleanedCount = cleanedCount.substring(0, cleanedCount.length() - 1).trim();
                }
                try {
                    int parsed = Integer.parseInt(cleanedCount);
                    if (parsed < 0) {
                        rowErrors.add("인원 수는 0 이상이어야 합니다.");
                    } else {
                        memberCount = parsed;
                    }
                } catch (NumberFormatException e) {
                    rowErrors.add("인원 수는 숫자여야 합니다.");
                }
            }

            LocalDate establishedDate = null;
            if (rawEstablishedDate != null && !rawEstablishedDate.trim().isEmpty()) {
                establishedDate = parseDate(rawEstablishedDate.trim());
                if (establishedDate == null) {
                    rowErrors.add("설립일자 형식이 올바르지 않습니다. (예: 2020-03-15)");
                }
            }

            if (!rowErrors.isEmpty()) {
                errors.add(new ClubUploadResponse.ClubUploadError(
                    row.rowNumber(),
                    name.isEmpty() ? null : name,
                    String.join("; ", rowErrors)
                ));
                continue;
            }

            Club existing = existingByName.get(name);
            if (existing != null) {
                if ("SKIP".equals(policy)) {
                    skippedCount++;
                    continue;
                }
                if ("FAIL".equals(policy)) {
                    errors.add(new ClubUploadResponse.ClubUploadError(
                        row.rowNumber(),
                        name,
                        "이미 등록된 클럽/동호회/단체명입니다."
                    ));
                    continue;
                }
                // UPSERT
                existing.setRegion(region);
                existing.setRepresentativeName(representativeName);
                existing.setContact(contact);
                existing.setMemberCount(memberCount);
                existing.setEstablishedDate(establishedDate);
                existing.setUpdatedAt(now);
                repository.save(existing);
                updatedCount++;
            } else {
                Club created = new Club();
                created.setName(name);
                created.setRegion(region);
                created.setRepresentativeName(representativeName);
                created.setContact(contact);
                created.setMemberCount(memberCount);
                created.setEstablishedDate(establishedDate);
                created.setCreatedAt(now);
                created.setUpdatedAt(now);
                Club saved = repository.save(created);
                existingByName.put(name, saved);
                createdCount++;
            }
        }

        repository.flush();

        return new ClubUploadResponse(
            totalCount,
            createdCount + updatedCount,
            createdCount,
            updatedCount,
            skippedCount,
            errors.size(),
            errors
        );
    }

    private record ColumnIndex(
        int nameIdx,
        int regionIdx,
        int representativeIdx,
        int contactIdx,
        int memberCountIdx,
        int establishedDateIdx
    ) {}

    private static ColumnIndex resolveHeaderIndices(List<String> headers) {
        int nameIdx = -1;
        int regionIdx = -1;
        int repIdx = -1;
        int contactIdx = -1;
        int memberCountIdx = -1;
        int establishedDateIdx = -1;

        for (int i = 0; i < headers.size(); i++) {
            String h = normalizeHeader(headers.get(i));
            if (nameIdx < 0 && Set.of("클럽/동호회/단체", "클럽/동호회/단체명", "클럽명", "동호회명", "단체명", "클럽", "name").contains(h)) {
                nameIdx = i;
            } else if (regionIdx < 0 && Set.of("지역", "region").contains(h)) {
                regionIdx = i;
            } else if (repIdx < 0 && Set.of("회장/대표", "회장", "대표", "대표자", "대표자명", "representativename", "representative_name").contains(h)) {
                repIdx = i;
            } else if (contactIdx < 0 && Set.of("연락처", "전화번호", "contact", "phone").contains(h)) {
                contactIdx = i;
            } else if (memberCountIdx < 0 && Set.of("인원", "인원수", "회원수", "membercount", "member_count").contains(h)) {
                memberCountIdx = i;
            } else if (establishedDateIdx < 0 && Set.of("설립일자", "설립일", "창단일", "establisheddate", "established_date").contains(h)) {
                establishedDateIdx = i;
            }
        }
        return new ColumnIndex(nameIdx, regionIdx, repIdx, contactIdx, memberCountIdx, establishedDateIdx);
    }

    private static String normalizeHeader(String raw) {
        if (raw == null) return "";
        return raw.replace("\uFEFF", "").trim().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static String cellAt(List<String> cells, int idx) {
        if (idx < 0 || idx >= cells.size()) {
            return null;
        }
        return cells.get(idx);
    }

    private static String normalizeNullable(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static LocalDate parseDate(String text) {
        for (DateTimeFormatter fmt : DATE_FORMATTERS) {
            try {
                return LocalDate.parse(text, fmt);
            } catch (DateTimeParseException ignored) {
                // try next pattern
            }
        }
        return null;
    }
}
