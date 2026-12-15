package nailroad.domain.estimate.repository;

import java.time.LocalDateTime;
import nailroad.domain.estimate.entity.Estimate;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EstimateRepository extends JpaRepository<Estimate, Long> {

	/** 하루 요청 횟수 제한용. 취소·거절·만료된 요청도 센다. 여러 샵 요청도 Estimate 한 건이라 1건으로 센다. */
	long countByUser_IdAndCreatedAtGreaterThanEqual(Long userId, LocalDateTime since);
}
