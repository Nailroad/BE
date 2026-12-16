package nailroad.domain.estimate.repository;

import java.util.List;
import nailroad.domain.estimate.entity.EstimateSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EstimateScheduleRepository extends JpaRepository<EstimateSchedule, Long> {

	/** 견적서에 담긴 예약 가능 일정을 디자이너와 함께 시작 시각 순으로 가져온다. */
	@Query("""
		select schedule from EstimateSchedule schedule
		join fetch schedule.designer
		where schedule.estimateResponse.id = :estimateResponseId
		order by schedule.startsAt, schedule.id
		""")
	List<EstimateSchedule> findAllWithDesigner(@Param("estimateResponseId") Long estimateResponseId);
}
