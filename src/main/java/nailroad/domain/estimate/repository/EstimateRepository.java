package nailroad.domain.estimate.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.enums.CustomerEstimateFilter;
import nailroad.domain.estimate.enums.CustomerEstimateStatus;
import nailroad.domain.reservation.enums.ReservationStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EstimateRepository extends JpaRepository<Estimate, Long> {

	/** 하루 요청 횟수 제한용. 취소·거절·만료된 요청도 센다. 여러 샵 요청도 Estimate 한 건이라 1건으로 센다. */
	long countByUser_IdAndCreatedAtGreaterThanEqual(Long userId, LocalDateTime since);

	/** 고객이 보낸 견적 요청을 최신순으로 커서 조회한다. 상태 탭은 견적 단위 상태(CustomerEstimateStatus)로 거른다. */
	default Slice<Estimate> findCustomerPage(Long userId, long cursor, LocalDateTime now,
			CustomerEstimateFilter filter, Pageable pageable) {
		// null이면 쿼리가 모든 고객의 견적을 주므로, 고객 목록에서는 막는다.
		return findPage(Objects.requireNonNull(userId), cursor, now, filter, pageable);
	}

	/** 관리자 견적 내역 목록. 모든 고객의 견적을 고객 목록과 같은 탭 규칙으로 최신순 커서 조회한다. */
	default Slice<Estimate> findAdminPage(long cursor, LocalDateTime now, CustomerEstimateFilter filter,
			Pageable pageable) {
		return findPage(null, cursor, now, filter, pageable);
	}

	private Slice<Estimate> findPage(Long userId, long cursor, LocalDateTime now, CustomerEstimateFilter filter,
			Pageable pageable) {
		return findCustomerPage(userId, cursor, now, CustomerEstimateStatus.RESERVATION_STATUSES,
			filter.includes(CustomerEstimateStatus.RESERVED), filter.includes(CustomerEstimateStatus.ARRIVED),
			filter.includes(CustomerEstimateStatus.REQUESTED),
			filter.includes(CustomerEstimateStatus.DECLINED) || filter.includes(CustomerEstimateStatus.EXPIRED),
			pageable);
	}

	/**
	 * CustomerEstimateStatus.of와 같은 순서로 상태를 정해 거른다: 예약 완료 → 견적 도착 → 견적 요청 → 만료/거절.
	 * 만료/거절은 앞의 세 상태가 모두 아닌 견적이다. userId가 null이면 모든 고객의 견적이다.
	 */
	@Query("""
		select estimate from Estimate estimate
		join fetch estimate.user
		where (:userId is null or estimate.user.id = :userId)
		  and estimate.id < :cursor
		  and ((:reserved = true and exists (
		          select 1 from Reservation reservation
		          where reservation.estimateSchedule.estimateResponse.estimate = estimate
		            and reservation.status in :reservationStatuses))
		    or (not exists (
		          select 1 from Reservation reservation
		          where reservation.estimateSchedule.estimateResponse.estimate = estimate
		            and reservation.status in :reservationStatuses)
		        and ((:arrived = true and exists (
		                select 1 from EstimateResponse response
		                where response.estimate = estimate
		                  and response.status = nailroad.domain.estimate.enums.EstimateResponseStatus.PROPOSED
		                  and response.expiresAt > :now))
		          or (not exists (
		                select 1 from EstimateResponse response
		                where response.estimate = estimate
		                  and response.status = nailroad.domain.estimate.enums.EstimateResponseStatus.PROPOSED
		                  and response.expiresAt > :now)
		              and ((:requested = true and exists (
		                      select 1 from EstimateResponse response
		                      where response.estimate = estimate
		                        and response.status = nailroad.domain.estimate.enums.EstimateResponseStatus.PENDING
		                        and response.expiresAt > :now))
		                or (:closed = true and not exists (
		                      select 1 from EstimateResponse response
		                      where response.estimate = estimate
		                        and response.status = nailroad.domain.estimate.enums.EstimateResponseStatus.PENDING
		                        and response.expiresAt > :now)))))))
		order by estimate.id desc
		""")
	Slice<Estimate> findCustomerPage(@Param("userId") Long userId, @Param("cursor") long cursor,
		@Param("now") LocalDateTime now, @Param("reservationStatuses") Collection<ReservationStatus> reservationStatuses,
		@Param("reserved") boolean reserved, @Param("arrived") boolean arrived, @Param("requested") boolean requested,
		@Param("closed") boolean closed, Pageable pageable);

	/** 견적들 중 예약 완료(진행 중이거나 시술이 끝난 예약이 있는)인 견적 ID */
	@Query("""
		select distinct reservation.estimateSchedule.estimateResponse.estimate.id from Reservation reservation
		where reservation.estimateSchedule.estimateResponse.estimate.id in :estimateIds
		  and reservation.status in :reservationStatuses
		""")
	Set<Long> findReservedIds(@Param("estimateIds") Collection<Long> estimateIds,
		@Param("reservationStatuses") Collection<ReservationStatus> reservationStatuses);

	default Set<Long> findReservedIds(Collection<Long> estimateIds) {
		return estimateIds.isEmpty() ? Set.of()
			: findReservedIds(estimateIds, CustomerEstimateStatus.RESERVATION_STATUSES);
	}
}
