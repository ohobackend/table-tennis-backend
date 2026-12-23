package com.tabletennis.app.domain.entry;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "competition_entry_member")
@Getter @Setter
public class CompetitionEntryMember {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "entry_id", nullable = false)
    private Long entryId;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "member_order", nullable = false)
    private Integer memberOrder;
}
