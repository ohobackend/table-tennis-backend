package com.tabletennis.app.domain.criteria;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.domain.criteria.dto.EventCriteriaRequest;
import com.tabletennis.app.domain.criteria.dto.EventCriteriaResponse;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventCriteriaService {
    private static final Set<String> VALID_CATEGORIES = Set.of("SINGLES", "DOUBLES", "MIXED_DOUBLES", "TEAM");

    private final EventCriteriaRepository repository;
    private final EntityManager em;

    public static String categoryLabelFor(String category) {
        return switch (category) {
            case "SINGLES" -> "개인단식";
            case "DOUBLES" -> "개인복식";
            case "MIXED_DOUBLES" -> "혼합복식";
            case "TEAM" -> "단체전";
            default -> throw new ApiException(ErrorCode.VALIDATION_ERROR,
                "category는 SINGLES, DOUBLES, MIXED_DOUBLES, TEAM 중 하나여야 합니다.");
        };
    }

    public EventCriteria require(int criteriaId) {
        return repository.findById(criteriaId)
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "종목 기준을 찾을 수 없습니다."));
    }

    public List<EventCriteriaResponse> list(String category) {
        if (category == null || category.isBlank()) {
            return repository.findAllByOrderByDisplayOrderAscCriteriaIdAsc().stream()
                .map(EventCriteriaResponse::from)
                .toList();
        }
        String normalized = category.trim();
        if (!VALID_CATEGORIES.contains(normalized)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                "category는 SINGLES, DOUBLES, MIXED_DOUBLES, TEAM 중 하나여야 합니다.");
        }
        return repository.findByCategoryOrderByDisplayOrderAscCriteriaIdAsc(normalized).stream()
            .map(EventCriteriaResponse::from)
            .toList();
    }

    public EventCriteriaResponse get(int criteriaId) {
        return EventCriteriaResponse.from(require(criteriaId));
    }

    private void validateBusiness(EventCriteriaRequest r, Integer excludeCriteriaId) {
        if (r.handicapSumMin() != null && r.handicapSumMax() != null && r.handicapSumMin() > r.handicapSumMax()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                "handicapSumMin은 handicapSumMax 이하이어야 합니다.");
        }
        String trimmedName = r.name().trim();
        boolean dup = excludeCriteriaId == null
            ? repository.existsByNameIgnoreCase(trimmedName)
            : repository.existsByNameIgnoreCaseAndCriteriaIdNot(trimmedName, excludeCriteriaId);
        if (dup) {
            throw new ApiException(ErrorCode.CONFLICT, "동일한 이름의 종목 기준이 이미 존재합니다: " + trimmedName);
        }
    }

    private int nextDisplayOrder() {
        return ((Number) em.createNativeQuery("select coalesce(max(display_order), 0) + 1 from event_criteria")
            .getSingleResult()).intValue();
    }

    private void apply(EventCriteriaRequest r, EventCriteria target, int resolvedDisplayOrder) {
        target.setCategory(r.category());
        target.setCategoryLabel(categoryLabelFor(r.category()));
        target.setName(r.name().trim());
        target.setGender(r.resolvedGender());
        target.setRegionScope(r.regionScope());
        target.setDivisionRange(r.divisionRange().trim());
        target.setHandicapSumMin(r.handicapSumMin());
        target.setHandicapSumMax(r.handicapSumMax());
        target.setMaxHandicap(r.maxHandicap());
        target.setDescription(r.description() != null && !r.description().isBlank() ? r.description().trim() : r.description());
        target.setDisplayOrder(resolvedDisplayOrder);
    }

    @Transactional
    public EventCriteriaResponse create(EventCriteriaRequest request) {
        validateBusiness(request, null);
        return save(new EventCriteria(), request);
    }

    @Transactional
    public EventCriteriaResponse update(int criteriaId, EventCriteriaRequest request) {
        EventCriteria entity = require(criteriaId);
        validateBusiness(request, criteriaId);
        return save(entity, request);
    }

    private EventCriteriaResponse save(EventCriteria entity, EventCriteriaRequest request) {
        int order = request.displayOrder() != null ? request.displayOrder() : nextDisplayOrder();
        apply(request, entity, order);
        return EventCriteriaResponse.from(repository.saveAndFlush(entity));
    }

    @Transactional
    public void delete(int criteriaId) {
        EventCriteria entity = repository.findForDeletion(criteriaId)
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "종목 기준을 찾을 수 없습니다."));
        long refCount = ((Number) em.createNativeQuery(
            "select count(*) from competition where criteria_id = :cid")
            .setParameter("cid", criteriaId)
            .getSingleResult()).longValue();
        if (refCount > 0) {
            throw new ApiException(ErrorCode.CONFLICT, "사용 중인 종목 기준은 삭제할 수 없습니다.");
        }
        repository.delete(entity);
        repository.flush();
    }
}
