package com.tabletennis.app.domain.club;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import java.util.Optional;

public interface ClubRepository extends JpaRepository<Club, Long>, JpaSpecificationExecutor<Club> {
    boolean existsByName(String name);
    boolean existsByNameAndClubIdNot(String name, Long clubId);
    Optional<Club> findByName(String name);
}
