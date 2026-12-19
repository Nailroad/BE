package nailroad.domain.reservation.repository;

import java.util.List;
import java.util.Optional;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.ReservationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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

	/** 환불을 마친 예약금 정보를 최근 환불순으로 조회한다. */
	@Query(WITH_CUSTOMER_AND_SHOP + """
		WHERE payment.refundedAt IS NOT NULL
		ORDER BY payment.refundedAt DESC, reservation.id DESC
		""")
	List<ReservationPayment> findAllRefunded();

	/** 이 예약이 환불 대기이면 예약금 정보를 조회한다. */
	@Query("SELECT payment FROM ReservationPayment payment JOIN payment.reservation reservation "
		+ "WHERE reservation.id = :reservationId AND " + PENDING_REFUND)
	Optional<ReservationPayment> findPendingRefund(@Param("reservationId") Long reservationId);

	/** 이 고객에게 아직 환불하지 않은 예약이 있는지 확인한다. */
	@Query("SELECT COUNT(payment) > 0 FROM ReservationPayment payment JOIN payment.reservation reservation "
		+ "WHERE reservation.user.id = :userId AND " + PENDING_REFUND)
	boolean existsPendingRefundByUserId(@Param("userId") Long userId);

	/** 탈퇴하는 고객이 남긴 환불 계좌를 지운다. 환불 기록은 남긴다. */
	@Modifying
	@Query("""
		UPDATE ReservationPayment payment
		SET payment.refundBankName = NULL, payment.refundAccountNumber = NULL, payment.refundAccountHolder = NULL
		WHERE payment.id IN (
		  SELECT reservation.id FROM Reservation reservation WHERE reservation.user.id = :userId)
		""")
	void clearRefundAccountsByUserId(@Param("userId") Long userId);
}
