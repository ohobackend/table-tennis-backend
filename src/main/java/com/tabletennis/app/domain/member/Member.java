package com.tabletennis.app.domain.member;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.OffsetDateTime;

@Entity
@Table(name = "member")
@Getter @Setter
public class Member {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_id")
    private Long memberId;

    @Column(name = "name", length = 30, nullable = false)
    private String name;

    @Column(name = "gender", length = 1, nullable = false)
    private String gender;

    @Column(name = "division", length = 20, nullable = false)
    private String division;

    @Column(name = "open_division", length = 20)
    private String openDivision;

    @Column(name = "club_name", length = 50)
    private String clubName;

    @Column(name = "birth_year")
    private Integer birthYear;

    @Column(name = "is_local", nullable = false)
    private Boolean isLocal = false;

    @Column(name = "is_hope_eligible", nullable = false)
    private Boolean isHopeEligible = false;

    @Column(name = "notes", length = 200)
    private String notes;

    @Column(name = "user_id")
    private Integer userId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
