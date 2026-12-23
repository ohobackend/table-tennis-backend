package com.tabletennis.app.domain.criteria.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tabletennis.app.domain.criteria.EventCriteria;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record EventCriteriaResponse(
    Integer criteriaId,
    String category,
    String categoryLabel,
    String name,
    String gender,
    String regionScope,
    String divisionRange,
    Integer handicapSumMin,
    Integer handicapSumMax,
    Integer maxHandicap,
    String description,
    Integer displayOrder
) {
    public static EventCriteriaResponse from(EventCriteria e) {
        return new EventCriteriaResponse(
            e.getCriteriaId(),
            e.getCategory(),
            e.getCategoryLabel(),
            e.getName(),
            e.getGender(),
            e.getRegionScope(),
            e.getDivisionRange(),
            e.getHandicapSumMin(),
            e.getHandicapSumMax(),
            e.getMaxHandicap(),
            e.getDescription(),
            e.getDisplayOrder()
        );
    }
}
