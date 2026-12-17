package nailroad.domain.reservation.repository;

import java.util.List;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.ReservationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 예약금 정보. ID는 예약 ID와 같다. */
public interface ReservationPaymentRepository extends JpaRepository<ReservationPayment, Long> {

	/** 해당 상태인 예약의 예약금 정보를 고객·샵과 함께, 입금 기한이 가까운 순으로 조회한다. */
	@Query("""
		SELECT payment
		FROM ReservationPayment payment
		JOIN FETCH payment.reservation reservation
		JOIN FETCH reservation.user
		JOIN FETCH reservation.estimateSchedule schedule
		JOIN FETCH schedule.estimateResponse response
		JOIN FETCH response.shop
		WHERE reservation.status = :status
		ORDER BY payment.depositDueAt, reservation.id
		""")
	List<ReservationPayment> findAllByReservationStatus(@Param("status") ReservationStatus status);
}
