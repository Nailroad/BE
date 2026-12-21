package nailroad.domain.estimate.repository;

import java.util.Collection;
import java.util.List;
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

	/** 견적서에 담긴 예약 가능 일정을 디자이너와 함께 시작 시각 순으로 가져온다. */
	@Query("""
		SELECT schedule
		FROM EstimateSchedule schedule
		JOIN FETCH schedule.designer
		WHERE schedule.estimateResponse.id = :estimateResponseId
		ORDER BY schedule.startsAt, schedule.id
		""")
	List<EstimateSchedule> findAllWithDesigner(@Param("estimateResponseId") Long estimateResponseId);

	/** 여러 견적서의 예약 가능 일정을 디자이너와 함께 한 번에 가져온다(고객 견적 상세). 응답별 시작 시각 순이다. */
	@Query("""
		SELECT schedule
		FROM EstimateSchedule schedule
		JOIN FETCH schedule.designer
		WHERE schedule.estimateResponse.id IN :estimateResponseIds
		ORDER BY schedule.estimateResponse.id, schedule.startsAt, schedule.id
		""")
	List<EstimateSchedule> findAllWithDesignerByResponseIds(
		@Param("estimateResponseIds") Collection<Long> estimateResponseIds);
}
