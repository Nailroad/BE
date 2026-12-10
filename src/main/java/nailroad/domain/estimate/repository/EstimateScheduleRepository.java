package nailroad.domain.estimate.repository;

import java.util.Optional;
import nailroad.domain.estimate.entity.EstimateSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EstimateScheduleRepository extends JpaRepository<EstimateSchedule, Long> {

	/** 예약 신청 검증에 필요한 견적 응답과 견적을 함께 조회한다. */
	@Query("""
		SELECT schedule
		FROM EstimateSchedule schedule
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.estimate
		WHERE schedule.id = :scheduleId
		""")
	Optional<EstimateSchedule> findWithEstimateById(@Param("scheduleId") Long scheduleId);
}
