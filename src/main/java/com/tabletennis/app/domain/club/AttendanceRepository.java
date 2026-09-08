package com.tabletennis.app.domain.club;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface AttendanceRepository extends JpaRepository<Attendance,AttendanceId> {
 List<Attendance> findByIdScheduleId(int scheduleId);
}
