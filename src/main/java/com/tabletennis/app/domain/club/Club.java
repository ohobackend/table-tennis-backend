package com.tabletennis.app.domain.club;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity
@Table(name = "club")
@Getter @Setter
public class Club {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "club_id")
    private Long clubId;

    @Column(name = "name", length = 100, nullable = false, unique = true)
    private String name;

    @Column(name = "region", length = 100)
    private String region;

    @Column(name = "representative_name", length = 50)
    private String representativeName;

    @Column(name = "contact", length = 50)
    private String contact;

    @Column(name = "member_count", nullable = false)
    private Integer memberCount = 0;

    @Column(name = "established_date")
    private LocalDate establishedDate;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
