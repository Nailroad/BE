package nailroad.domain.reservation.repository;

import java.util.List;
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
}
