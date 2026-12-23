package com.tabletennis.app.domain.criteria;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "event_criteria")
@Getter @Setter
public class EventCriteria {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "criteria_id")
    private Integer criteriaId;

    @Column(name = "category", length = 30, nullable = false)
    private String category;

    @Column(name = "category_label", length = 30, nullable = false)
    private String categoryLabel;

    @Column(name = "name", length = 100, nullable = false, unique = true)
    private String name;

    @Column(name = "gender", length = 10, nullable = false)
    private String gender;

    @Column(name = "region_scope", length = 20, nullable = false)
    private String regionScope;

    @Column(name = "division_range", length = 50, nullable = false)
    private String divisionRange;

    @Column(name = "handicap_sum_min")
    private Integer handicapSumMin;

    @Column(name = "handicap_sum_max")
    private Integer handicapSumMax;

    @Column(name = "max_handicap")
    private Integer maxHandicap;

    @Column(name = "description", length = 300, nullable = false)
    private String description;

    @Column(name = "display_order", nullable = false)
    private Integer displayOrder;
}
