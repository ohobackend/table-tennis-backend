package com.tabletennis.app.domain.member;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.common.util.Queries;
import com.tabletennis.app.domain.member.dto.MemberRequest;
import com.tabletennis.app.domain.member.dto.MemberResponse;
import com.tabletennis.app.domain.user.UserRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Set<String> ALLOWED_SORTS = Set.of(
        "memberId", "name", "gender", "division", "openDivision", "clubName", "birthYear", "isLocal", "isHopeEligible", "createdAt", "updatedAt"
    );

    private final MemberRepository repository;
    private final UserRepository userRepository;
    private final EntityManager em;

    public Member require(long memberId) {
        return repository.findById(memberId)
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "해당 회원을 찾을 수 없습니다."));
    }

    public ApiResponse<List<MemberResponse>> list(
        String keyword,
        String division,
        String openDivision,
        String gender,
        Boolean isLocal,
        int page,
        int size,
        String sort
    ) {
        Specification<Member> spec = Queries.search(keyword, "name", "clubName", "division", "openDivision");
        if (division != null && !division.isBlank()) {
            spec = spec.and(Queries.eq("division", division.trim()));
        }
        if (openDivision != null && !openDivision.isBlank()) {
            spec = spec.and(Queries.eq("openDivision", openDivision.trim()));
        }
        if (gender != null && !gender.isBlank()) {
            String g = gender.trim();
            if (!Set.of("M", "F").contains(g)) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "성별 필터는 M 또는 F여야 합니다.");
            }
            spec = spec.and(Queries.eq("gender", g));
        }
        if (isLocal != null) {
            spec = spec.and(Queries.eq("isLocal", isLocal));
        }
        var pageable = Queries.zeroBasedPage(page, size, sort, "name", ALLOWED_SORTS);
        var result = repository.findAll(spec, pageable);
        return ApiResponse.page(result.map(MemberResponse::from).getContent(), page, size, result.getTotalElements());
    }

    public MemberResponse get(long memberId) {
        return MemberResponse.from(require(memberId));
    }

    private void validateBusiness(MemberRequest r) {
        int currentYear = LocalDate.now(SEOUL).getYear();
        if (r.birthYear() != null && (r.birthYear() < 1900 || r.birthYear() > currentYear)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                "출생연도는 1900년부터 " + currentYear + "년 사이여야 합니다.");
        }
        if (r.userId() != null && !userRepository.existsById(r.userId())) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "존재하지 않는 사용자 계정(userId)입니다.");
        }
    }

    private void apply(MemberRequest r, Member m) {
        m.setName(r.name().trim());
        m.setGender(r.gender());
        m.setDivision(r.division());
        m.setOpenDivision(r.openDivision() != null && !r.openDivision().isBlank() ? r.openDivision().trim() : null);
        m.setClubName(r.clubName() != null && !r.clubName().isBlank() ? r.clubName().trim() : null);
        m.setBirthYear(r.birthYear());
        m.setIsLocal(Boolean.TRUE.equals(r.isLocal()));
        m.setIsHopeEligible(Boolean.TRUE.equals(r.isHopeEligible()));
        m.setNotes(r.notes());
        m.setUserId(r.userId());
    }

    @Transactional
    public MemberResponse create(MemberRequest r) {
        validateBusiness(r);
        OffsetDateTime now = OffsetDateTime.now(SEOUL);
        Member m = new Member();
        apply(r, m);
        m.setCreatedAt(now);
        m.setUpdatedAt(now);
        return MemberResponse.from(repository.saveAndFlush(m));
    }

    @Transactional
    public MemberResponse update(long memberId, MemberRequest r) {
        validateBusiness(r);
        Member m = require(memberId);
        apply(r, m);
        m.setUpdatedAt(OffsetDateTime.now(SEOUL));
        return MemberResponse.from(repository.saveAndFlush(m));
    }

    @Transactional
    public void delete(long memberId) {
        Member m = require(memberId);
        long usedCount = ((Number) em.createNativeQuery(
            "select count(*) from competition_entry_member where member_id = :mid")
            .setParameter("mid", memberId)
            .getSingleResult()).longValue();
        if (usedCount > 0) {
            throw new ApiException(ErrorCode.CONFLICT,
                "대회 참가 엔트리에 등록된 회원은 삭제할 수 없습니다. 참가 엔트리를 먼저 삭제해 주세요.");
        }
        repository.delete(m);
        repository.flush();
    }
}
