package com.tabletennis.app.domain.entry;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.OffsetDateTime;

@Entity
@Table(name = "competition_entry")
@Getter @Setter
public class CompetitionEntry {
    public static final String KIND_INDIVIDUAL = "INDIVIDUAL";
    public static final String KIND_PAIR = "PAIR";
    public static final String KIND_TEAM = "TEAM";

    public static final String GEN_MANUAL = "MANUAL";
    public static final String GEN_AUTO = "AUTO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "entry_id")
    private Long entryId;

    @Column(name = "competition_id", nullable = false)
    private Integer competitionId;

    @Column(name = "entry_no", nullable = false)
    private Integer entryNo;

    @Column(name = "entry_kind", length = 20, nullable = false)
    private String entryKind = KIND_INDIVIDUAL;

    @Column(name = "team_generation_type", length = 20, nullable = false)
    private String teamGenerationType = GEN_MANUAL;

    @Column(name = "auto_batch_id", length = 36)
    private String autoBatchId;

    @Column(name = "team_no")
    private Integer teamNo;

    @Column(name = "eligibility_status", length = 20, nullable = false)
    private String eligibilityStatus = "CONFIRMED";

    @Column(name = "eligibility_message", length = 300)
    private String eligibilityMessage;

    @Column(name = "attended", nullable = false)
    private Boolean attended = true;

    @Column(name = "seed_number")
    private Integer seedNumber;

    @Column(name = "notes", length = 200)
    private String notes;

    @Column(name = "group_id")
    private Integer groupId;

    @Column(name = "group_order")
    private Integer groupOrder;

    @Column(name = "group_rank")
    private Integer groupRank;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
