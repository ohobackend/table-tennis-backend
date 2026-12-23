package com.tabletennis.app.domain.criteria;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.domain.criteria.dto.EventCriteriaResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventCriteriaService {
    private static final Set<String> VALID_CATEGORIES = Set.of("SINGLES", "DOUBLES", "MIXED_DOUBLES");
    private final EventCriteriaRepository repository;

    public EventCriteria require(int criteriaId) {
        return repository.findById(criteriaId)
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "종목 기준을 찾을 수 없습니다."));
    }

    public List<EventCriteriaResponse> list(String category) {
        if (category == null || category.isBlank()) {
            return repository.findAllByOrderByDisplayOrderAsc().stream()
                .map(EventCriteriaResponse::from)
                .toList();
        }
        String normalized = category.trim();
        if (!VALID_CATEGORIES.contains(normalized)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                "category는 SINGLES, DOUBLES, MIXED_DOUBLES 중 하나여야 합니다.");
        }
        return repository.findByCategoryOrderByDisplayOrderAsc(normalized).stream()
            .map(EventCriteriaResponse::from)
            .toList();
    }

    public EventCriteriaResponse get(int criteriaId) {
        return EventCriteriaResponse.from(require(criteriaId));
    }
}
