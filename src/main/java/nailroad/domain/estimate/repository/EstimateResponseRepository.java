package nailroad.domain.estimate.repository;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EstimateResponseRepository extends JpaRepository<EstimateResponse, Long> {

	/**
	 * 한 고객이 한 샵에 가진 활성 견적 요청 수.
	 * 활성 = 사장님 답변을 기다리는 요청(PENDING) 또는 사장님 견적서를 받고 고객 선택을 기다리는 요청(PROPOSED) 중
	 * 응답별 만료 시각(expiresAt)이 지나지 않은 것. 자동 만료 처리가 생기기 전이라 만료 시각으로 거른다.
	 */
	@Query("""
		select count(response) from EstimateResponse response
		where response.estimate.user.id = :userId
		  and response.shop.id = :shopId
		  and response.status in (nailroad.domain.estimate.enums.EstimateResponseStatus.PENDING,
		                          nailroad.domain.estimate.enums.EstimateResponseStatus.PROPOSED)
		  and response.expiresAt > :now
		""")
	long countActiveByUserAndShop(@Param("userId") Long userId, @Param("shopId") Long shopId,
		@Param("now") LocalDateTime now);

	/** 샵을 삭제할 때 그 샵의 활성 견적 요청과 견적서를 닫는다. 이미 끝났거나 만료된 응답은 그대로 둔다. */
	@Modifying
	@Query("""
		update EstimateResponse response
		set response.status = nailroad.domain.estimate.enums.EstimateResponseStatus.AUTO_CLOSED
		where response.shop.id = :shopId
		  and response.status in (nailroad.domain.estimate.enums.EstimateResponseStatus.PENDING,
		                          nailroad.domain.estimate.enums.EstimateResponseStatus.PROPOSED)
		  and response.expiresAt > :now
		""")
	void closeActiveByShopId(@Param("shopId") Long shopId, @Param("now") LocalDateTime now);

	/**
	 * 한 샵이 받은 견적 응답을 최신순으로 커서 조회한다. 목록 표시에 쓰는 견적·고객을 함께 가져온다.
	 * 자동 만료 처리가 생기기 전이라, 응답 만료 시각이 지난 PENDING / PROPOSED는 EXPIRED로 보고 상태를 거른다.
	 */
	default Slice<EstimateResponse> findShopPage(Long shopId, long cursor, LocalDateTime now,
			Collection<EstimateResponseStatus> statuses, Pageable pageable) {
		return findShopPage(shopId, cursor, now, statuses,
			statuses.contains(EstimateResponseStatus.EXPIRED), pageable);
	}

	/**
	 * statuses는 저장된 상태로 비교하되 만료 시각이 지난 PENDING / PROPOSED는 빼고,
	 * 그 응답들은 includeOverdue일 때(= EXPIRED를 보는 탭)만 넣는다.
	 * CASE 식을 IN의 왼쪽에 두면 Hibernate가 컬렉션 파라미터의 타입을 정하지 못해 이렇게 나눠 쓴다.
	 */
	@Query("""
		select response from EstimateResponse response
		join fetch response.estimate estimate
		join fetch estimate.user
		where response.shop.id = :shopId
		  and response.id < :cursor
		  and ((response.status in :statuses
		        and (response.status not in (nailroad.domain.estimate.enums.EstimateResponseStatus.PENDING,
		                                     nailroad.domain.estimate.enums.EstimateResponseStatus.PROPOSED)
		             or response.expiresAt > :now))
		    or (:includeOverdue = true
		        and response.status in (nailroad.domain.estimate.enums.EstimateResponseStatus.PENDING,
		                                nailroad.domain.estimate.enums.EstimateResponseStatus.PROPOSED)
		        and response.expiresAt <= :now))
		order by response.id desc
		""")
	Slice<EstimateResponse> findShopPage(@Param("shopId") Long shopId, @Param("cursor") long cursor,
		@Param("now") LocalDateTime now, @Param("statuses") Collection<EstimateResponseStatus> statuses,
		@Param("includeOverdue") boolean includeOverdue, Pageable pageable);

	/** 견적 하나가 받은 샵별 응답을 샵과 함께 응답 ID 순으로 가져온다(고객 견적 상세). */
	@Query("""
		select response from EstimateResponse response
		join fetch response.shop
		where response.estimate.id = :estimateId
		order by response.id
		""")
	List<EstimateResponse> findAllWithShopByEstimateId(@Param("estimateId") Long estimateId);

	/** 견적들이 받은 샵별 응답을 샵과 함께 한 번에 가져온다(고객 견적 목록). 견적마다 따로 조회하지 않게 한다. */
	@Query("""
		select response from EstimateResponse response
		join fetch response.shop
		where response.estimate.id in :estimateIds
		order by response.id
		""")
	List<EstimateResponse> findAllWithShopByEstimateIds(@Param("estimateIds") Collection<Long> estimateIds);

	/** 이 샵이 받은 견적 응답 하나를 견적·고객과 함께 가져온다. 다른 샵의 응답이면 비어 있다. */
	@Query("""
		select response from EstimateResponse response
		join fetch response.estimate estimate
		join fetch estimate.user
		where response.id = :id
		  and response.shop.id = :shopId
		""")
	Optional<EstimateResponse> findShopDetail(@Param("id") Long id, @Param("shopId") Long shopId);

	/** 이 샵이 받은 견적 응답 하나를 잠그고 가져온다. 같은 요청에 동시에 답해도 한 번만 반영된다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
		select response from EstimateResponse response
		where response.id = :id
		  and response.shop.id = :shopId
		""")
	Optional<EstimateResponse> findShopResponseForUpdate(@Param("id") Long id, @Param("shopId") Long shopId);

	/** 샵들 중 이 고객의 활성 견적 요청이 limit건 이상인 샵 ID. 후보 목록 표시와 여러 샵 요청 검증에 쓴다. 활성의 뜻은 위와 같다. */
	@Query("""
		select response.shop.id from EstimateResponse response
		where response.estimate.user.id = :userId
		  and response.shop.id in :shopIds
		  and response.status in (nailroad.domain.estimate.enums.EstimateResponseStatus.PENDING,
		                          nailroad.domain.estimate.enums.EstimateResponseStatus.PROPOSED)
		  and response.expiresAt > :now
		group by response.shop.id
		having count(response) >= :limit
		""")
	Set<Long> findShopIdsAtActiveLimit(@Param("userId") Long userId, @Param("shopIds") Collection<Long> shopIds,
		@Param("now") LocalDateTime now, @Param("limit") long limit);
}
