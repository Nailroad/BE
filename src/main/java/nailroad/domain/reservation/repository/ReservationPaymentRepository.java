package nailroad.domain.reservation.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.ReservationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 예약금 정보. ID는 예약 ID와 같다. */
public interface ReservationPaymentRepository extends JpaRepository<ReservationPayment, Long> {

	/** 예약금 정보를 예약, 고객, 샵과 함께 조회한다. */
	String WITH_CUSTOMER_AND_SHOP = """
		SELECT payment
		FROM ReservationPayment payment
		JOIN FETCH payment.reservation reservation
		JOIN FETCH reservation.user
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.shop
		""";

	/**
	 * 환불 대기 조건. 고객이 환불 계좌를 남기고 취소했거나, 입금 확인 후 고객이 아닌 쪽에서 취소한 예약이다.
	 * 환불 기한이 지나 취소한 고객은 계좌를 남길 수 없어 빠진다.
	 */
	String PENDING_REFUND = """
		payment.refundedAt IS NULL
		AND (payment.refundAccountNumber IS NOT NULL
		  OR (payment.depositVerifiedAt IS NOT NULL
		    AND reservation.cancelledBy <> nailroad.domain.reservation.enums.CancelledBy.CUSTOMER))
		""";

	/** 입금 확인 필요 조건. 입금 대기 중 취소돼, 고객이 입금했는지 운영팀이 통장에서 확인해야 하는 예약이다. */
	String UNVERIFIED_CANCEL = """
		payment.refundedAt IS NULL
		AND payment.depositVerifiedAt IS NULL
		AND reservation.cancelledAt IS NOT NULL
		""";

	/** 해당 상태인 예약의 예약금 정보를 입금 기한이 가까운 순으로 조회한다. */
	@Query(WITH_CUSTOMER_AND_SHOP + """
		WHERE reservation.status = :status
		ORDER BY payment.depositDueAt, reservation.id
		""")
	List<ReservationPayment> findAllByReservationStatus(@Param("status") ReservationStatus status);

	/** 입금 확인과 송금을 마친 예약금 정보를 최근 송금순으로 조회한다. */
	@Query(WITH_CUSTOMER_AND_SHOP + """
		WHERE payment.paidAt IS NOT NULL
		ORDER BY payment.paidAt DESC, reservation.id DESC
		""")
	List<ReservationPayment> findAllPaid();

	/** 환불 대기인 예약금 정보를 먼저 취소한 순으로 조회한다. */
	@Query(WITH_CUSTOMER_AND_SHOP + "WHERE " + PENDING_REFUND + "ORDER BY reservation.cancelledAt, reservation.id")
	List<ReservationPayment> findAllPendingRefunds();

	/** 기준 시각 뒤에 취소된 입금 확인 필요 예약금 정보를 최근 취소순으로 조회한다. */
	@Query(WITH_CUSTOMER_AND_SHOP + "WHERE " + UNVERIFIED_CANCEL + """
		AND reservation.cancelledAt >= :cancelledFrom
		ORDER BY reservation.cancelledAt DESC, reservation.id DESC
		""")
	List<ReservationPayment> findAllUnverifiedCancels(@Param("cancelledFrom") LocalDateTime cancelledFrom);

	/** 환불을 마친 예약금 정보를 최근 환불순으로 조회한다. */
	@Query(WITH_CUSTOMER_AND_SHOP + """
		WHERE payment.refundedAt IS NOT NULL
		ORDER BY payment.refundedAt DESC, reservation.id DESC
		""")
	List<ReservationPayment> findAllRefunded();

	/** 이 예약이 환불 대기이거나 입금 확인 필요이면 예약금 정보를 조회한다. */
	@Query("SELECT payment FROM ReservationPayment payment JOIN payment.reservation reservation "
		+ "WHERE reservation.id = :reservationId AND ((" + PENDING_REFUND + ") OR (" + UNVERIFIED_CANCEL + "))")
	Optional<ReservationPayment> findUnrefunded(@Param("reservationId") Long reservationId);

	/** 이 고객에게 아직 환불하지 않은 예약이 있는지 확인한다. */
	@Query("SELECT COUNT(payment) > 0 FROM ReservationPayment payment JOIN payment.reservation reservation "
		+ "WHERE reservation.user.id = :userId AND " + PENDING_REFUND)
	boolean existsPendingRefundByUserId(@Param("userId") Long userId);
}
