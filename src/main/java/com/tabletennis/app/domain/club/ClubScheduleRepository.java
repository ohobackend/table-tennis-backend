package com.tabletennis.app.domain.club;
import org.springframework.data.jpa.repository.*;
import java.util.Optional;
public interface ClubScheduleRepository extends JpaRepository<ClubSchedule,Integer>,JpaSpecificationExecutor<ClubSchedule> {
 Optional<ClubSchedule> findByScheduleId(int scheduleId);
}
