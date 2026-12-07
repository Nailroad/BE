package nailroad.domain.estimate.repository;

import java.time.LocalDateTime;
import nailroad.domain.estimate.entity.EstimateResponse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EstimateResponseRepository extends JpaRepository<EstimateResponse, Long> {

	/**
	 * 한 고객이 한 샵에 가진 활성 견적 요청 수.
	 * 활성 = 사장님이 아직 응답하지 않았고 요청이 만료되지 않은 요청(PENDING), 또는 사장님이 제안해 고객 선택을 기다리는 요청(PROPOSED).
	 * 자동 만료 처리가 생기기 전이라 PENDING은 만료 시각으로 한 번 더 거른다.
	 */
	@Query("""
		select count(response) from EstimateResponse response
		where response.estimate.user.id = :userId
		  and response.shop.id = :shopId
		  and (response.status = nailroad.domain.estimate.enums.EstimateResponseStatus.PROPOSED
		       or (response.status = nailroad.domain.estimate.enums.EstimateResponseStatus.PENDING
		           and response.estimate.expiresAt > :now))
		""")
	long countActiveByUserAndShop(@Param("userId") Long userId, @Param("shopId") Long shopId,
		@Param("now") LocalDateTime now);
}
