package nailroad.domain.reservation.repository;

import nailroad.domain.reservation.entity.ReservationPayment;
import org.springframework.data.jpa.repository.JpaRepository;

/** 예약금 정보. ID는 예약 ID와 같다. */
public interface ReservationPaymentRepository extends JpaRepository<ReservationPayment, Long> {
}
