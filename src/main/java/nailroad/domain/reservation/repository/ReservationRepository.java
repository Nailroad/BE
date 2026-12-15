package nailroad.domain.reservation.repository;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.enums.ReservationStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

	/** 진행 중인 상태이거나, 확정된 상태인데 아직 시술(방문)이 끝나지 않은 예약이 있는지 확인한다. */
	@Query("""
		SELECT COUNT(reservation) > 0
		FROM Reservation reservation
		WHERE reservation.user.id = :userId
		  AND (reservation.status IN :inProgressStatuses
		    OR (reservation.status IN :scheduledStatuses AND reservation.endsAt > :now))
		""")
	boolean existsActiveByUserId(@Param("userId") Long userId,
		@Param("inProgressStatuses") Collection<ReservationStatus> inProgressStatuses,
		@Param("scheduledStatuses") Collection<ReservationStatus> scheduledStatuses,
		@Param("now") LocalDateTime now);

	/** 이 디자이너에게 해당 상태이면서 [startsAt, endsAt)와 시간이 겹치는 예약이 있는지 확인한다. 맞닿기만 하면 겹치지 않는다. */
	@Query("""
		SELECT COUNT(reservation) > 0
		FROM Reservation reservation
		WHERE reservation.estimateSchedule.designer.id = :designerId
		  AND reservation.status IN :statuses
		  AND reservation.startsAt < :endsAt
		  AND reservation.endsAt > :startsAt
		""")
	boolean existsOverlappingByDesignerId(@Param("designerId") Long designerId,
		@Param("statuses") Collection<ReservationStatus> statuses,
		@Param("startsAt") LocalDateTime startsAt,
		@Param("endsAt") LocalDateTime endsAt);

	/** 이 견적 응답의 일정으로 신청한 예약 중 해당 상태인 예약이 있는지 확인한다. */
	@Query("""
		SELECT COUNT(reservation) > 0
		FROM Reservation reservation
		WHERE reservation.estimateSchedule.estimateResponse.id = :estimateResponseId
		  AND reservation.status = :status
		""")
	boolean existsByEstimateResponseIdAndStatus(@Param("estimateResponseId") Long estimateResponseId,
		@Param("status") ReservationStatus status);

	/** 이 사장님 샵의 예약을 최근에 신청한 순서로, 커서(예약 ID)보다 먼저 신청한 것만 조회한다. */
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		JOIN FETCH reservation.user
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.estimate
		WHERE response.shop.user.id = :ownerId
		  AND reservation.id < :cursor
		ORDER BY reservation.id DESC
		""")
	Slice<Reservation> findOwnerPage(@Param("ownerId") Long ownerId, @Param("cursor") long cursor, Pageable pageable);

	/** 이 사장님 샵의 예약이면 상세 화면에 필요한 견적·디자이너와 함께 조회한다. */
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		JOIN FETCH reservation.user
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.designer
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.estimate
		WHERE reservation.id = :reservationId
		  AND response.shop.user.id = :ownerId
		""")
	Optional<Reservation> findOwnerDetail(@Param("ownerId") Long ownerId, @Param("reservationId") Long reservationId);

	/** 이 사장님 샵의 예약이면 잠그고 조회한다. 같은 예약을 동시에 처리해도 한 번만 반영되게 한다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		WHERE reservation.id = :reservationId
		  AND reservation.estimateSchedule.estimateResponse.shop.user.id = :ownerId
		""")
	Optional<Reservation> findOwnerReservationForUpdate(@Param("ownerId") Long ownerId,
		@Param("reservationId") Long reservationId);

	/** 고객의 진행 중인 예약을 조회한다. 진행 중인 상태이거나, 확정됐지만 시술 종료 시각이 지나지 않은 예약이다. */
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.estimate
		JOIN FETCH response.shop
		WHERE reservation.user.id = :userId
		  AND (reservation.status IN :inProgressStatuses
		    OR (reservation.status IN :scheduledStatuses AND reservation.endsAt > :now))
		ORDER BY reservation.id DESC
		""")
	List<Reservation> findCurrentByUserId(@Param("userId") Long userId,
		@Param("inProgressStatuses") Collection<ReservationStatus> inProgressStatuses,
		@Param("scheduledStatuses") Collection<ReservationStatus> scheduledStatuses,
		@Param("now") LocalDateTime now, Pageable pageable);

	/**
	 * 고객의 지난 예약을 최근에 신청한 순서로, 커서(예약 ID)보다 먼저 신청한 것만 조회한다.
	 * 거절·취소된 예약이거나, 확정됐고 시술 종료 시각이 지난 예약이다.
	 */
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.estimate
		JOIN FETCH response.shop
		WHERE reservation.user.id = :userId
		  AND (reservation.status IN :closedStatuses
		    OR (reservation.status IN :scheduledStatuses AND reservation.endsAt <= :now))
		  AND reservation.id < :cursor
		ORDER BY reservation.id DESC
		""")
	Slice<Reservation> findPastPageByUserId(@Param("userId") Long userId,
		@Param("closedStatuses") Collection<ReservationStatus> closedStatuses,
		@Param("scheduledStatuses") Collection<ReservationStatus> scheduledStatuses,
		@Param("now") LocalDateTime now, @Param("cursor") long cursor, Pageable pageable);

	/** 이 고객의 예약이면 상세 화면에 필요한 견적·샵과 함께 조회한다. */
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.estimate
		JOIN FETCH response.shop
		WHERE reservation.id = :reservationId
		  AND reservation.user.id = :userId
		""")
	Optional<Reservation> findCustomerDetail(@Param("userId") Long userId,
		@Param("reservationId") Long reservationId);
}
