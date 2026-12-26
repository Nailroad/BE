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
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

	/** 고객에게 해당 상태(진행 중)의 예약이 있는지 확인한다. */
	boolean existsByUser_IdAndStatusIn(Long userId, Collection<ReservationStatus> statuses);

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

	/** 이 사장님 샵의 해당 상태 예약을 최근에 신청한 순서로, 커서(예약 ID)보다 먼저 신청한 것만 조회한다. */
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		JOIN FETCH reservation.user
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.estimate
		WHERE response.shop.user.id = :ownerId
		  AND reservation.status IN :statuses
		  AND reservation.id < :cursor
		ORDER BY reservation.id DESC
		""")
	Slice<Reservation> findOwnerPage(@Param("ownerId") Long ownerId,
		@Param("statuses") Collection<ReservationStatus> statuses, @Param("cursor") long cursor, Pageable pageable);

	/** 이 사장님 샵의 해당 상태 예약 수를 센다. */
	@Query("""
		SELECT COUNT(reservation)
		FROM Reservation reservation
		WHERE reservation.estimateSchedule.estimateResponse.shop.user.id = :ownerId
		  AND reservation.status IN :statuses
		""")
	long countOwnerReservations(@Param("ownerId") Long ownerId,
		@Param("statuses") Collection<ReservationStatus> statuses);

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

	/** 예약을 잠그고 조회한다. 관리자의 입금 확인과 자동 취소가 겹쳐도 한쪽만 반영되게 한다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT reservation FROM Reservation reservation WHERE reservation.id = :reservationId")
	Optional<Reservation> findByIdForUpdate(@Param("reservationId") Long reservationId);

	/**
	 * 고객의 진행 중인 견적 응답(대기·제안)을, 예약한 견적 응답만 빼고 모두 자동 종료한다.
	 * 견적 도메인에 고객 견적 닫기 메서드가 생기면 그것으로 바꾼다.
	 */
	@Modifying
	@Query("""
		UPDATE EstimateResponse response
		SET response.status = nailroad.domain.estimate.enums.EstimateResponseStatus.AUTO_CLOSED
		WHERE response.status IN (nailroad.domain.estimate.enums.EstimateResponseStatus.PENDING,
		                          nailroad.domain.estimate.enums.EstimateResponseStatus.PROPOSED)
		  AND response.id <> :reservedResponseId
		  AND response.estimate.id IN (
		    SELECT estimate.id FROM Estimate estimate WHERE estimate.user.id = :userId)
		""")
	void closeOtherEstimateResponses(@Param("userId") Long userId,
		@Param("reservedResponseId") Long reservedResponseId);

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

	/** 이 고객의 예약이면 잠그고 조회한다. 자동 취소나 사장님 처리와 겹쳐도 한쪽만 반영되게 한다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Reservation> findByIdAndUser_Id(Long reservationId, Long userId);

	/** 고객의 진행 중인 예약을 조회한다. 예약 신청이 고객별로 잠겨 있어 진행 중인 예약은 하나뿐이다. */
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.estimate
		JOIN FETCH response.shop
		WHERE reservation.user.id = :userId
		  AND reservation.status IN :statuses
		""")
	Optional<Reservation> findCurrentByUserId(@Param("userId") Long userId,
		@Param("statuses") Collection<ReservationStatus> statuses);

	/** 고객의 지난 예약(해당 상태)을 최근에 신청한 순서로, 커서(예약 ID)보다 먼저 신청한 것만 조회한다. */
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.estimate
		JOIN FETCH response.shop
		WHERE reservation.user.id = :userId
		  AND reservation.status IN :statuses
		  AND reservation.id < :cursor
		ORDER BY reservation.id DESC
		""")
	Slice<Reservation> findPastPageByUserId(@Param("userId") Long userId,
		@Param("statuses") Collection<ReservationStatus> statuses, @Param("cursor") long cursor,
		Pageable pageable);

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

	/** 해당 상태로 기준 시각 이전에 신청한 예약을 잠그고 조회한다. (승인 기한이 지난 신청) */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		WHERE reservation.status = :status
		  AND reservation.createdAt <= :requestedBefore
		""")
	List<Reservation> findRequestedBeforeForUpdate(@Param("status") ReservationStatus status,
		@Param("requestedBefore") LocalDateTime requestedBefore);

	/** 해당 상태이면서 입금 기한이 지난 예약을 잠그고 조회한다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		WHERE reservation.status = :status
		  AND EXISTS (
		    SELECT payment
		    FROM ReservationPayment payment
		    WHERE payment.reservation = reservation
		      AND payment.depositDueAt <= :now)
		""")
	List<Reservation> findDepositOverdueForUpdate(@Param("status") ReservationStatus status,
		@Param("now") LocalDateTime now);

	/** 해당 상태이면서 시술 시작 시각이 지난 예약을 잠그고 조회한다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		WHERE reservation.status IN :statuses
		  AND reservation.startsAt <= :now
		""")
	List<Reservation> findStartedForUpdate(@Param("statuses") Collection<ReservationStatus> statuses,
		@Param("now") LocalDateTime now);

	/** 해당 상태이면서 시술 종료 시각이 지난 예약을 잠그고 조회한다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		WHERE reservation.status IN :statuses
		  AND reservation.endsAt <= :now
		""")
	List<Reservation> findEndedForUpdate(@Param("statuses") Collection<ReservationStatus> statuses,
		@Param("now") LocalDateTime now);

	/** 해당 상태이면서 시술이 from부터 until 전까지 시작하는 예약을 알림에 쓸 샵과 함께 조회한다. */
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.shop
		WHERE reservation.status IN :statuses
		  AND reservation.startsAt >= :from
		  AND reservation.startsAt < :until
		""")
	List<Reservation> findStartingBetween(@Param("statuses") Collection<ReservationStatus> statuses,
		@Param("from") LocalDateTime from, @Param("until") LocalDateTime until);

	/** 관리자 예약 내역. 해당 상태의 예약을 최근에 신청한 순서로, 커서(예약 ID)보다 먼저 신청한 것만 조회한다. */
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		JOIN FETCH reservation.user
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.shop
		WHERE reservation.status IN :statuses
		  AND reservation.id < :cursor
		ORDER BY reservation.id DESC
		""")
	Slice<Reservation> findAdminPage(@Param("statuses") Collection<ReservationStatus> statuses,
		@Param("cursor") long cursor, Pageable pageable);

	/** 관리자 예약 내역 상세. 고객, 디자이너, 견적, 견적 응답, 샵과 함께 조회한다. */
	@Query("""
		SELECT reservation
		FROM Reservation reservation
		JOIN FETCH reservation.user
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.designer
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.estimate
		JOIN FETCH response.shop
		WHERE reservation.id = :reservationId
		""")
	Optional<Reservation> findAdminDetail(@Param("reservationId") Long reservationId);
}
