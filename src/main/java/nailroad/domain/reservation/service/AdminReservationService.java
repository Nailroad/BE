package nailroad.domain.reservation.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.reservation.dto.response.AdminReservationQueryResponse.DepositPendingItem;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationPaymentRepository;
import nailroad.domain.shop.entity.Shop;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자가 예약금 입금을 확인할 예약을 조회한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminReservationService {

	private final ReservationPaymentRepository reservationPaymentRepository;

	public List<DepositPendingItem> getDepositPendingList() {
		return reservationPaymentRepository.findAllByReservationStatus(ReservationStatus.DEPOSIT_PENDING).stream()
			.map(this::toItem)
			.toList();
	}

	private DepositPendingItem toItem(ReservationPayment payment) {
		Reservation reservation = payment.getReservation();
		Shop shop = reservation.getEstimateSchedule().getEstimateResponse().getShop();
		return new DepositPendingItem(reservation.getId(), reservation.getUser().getName(),
			shop.getShopName(), shop.isEarlyPartner(), shop.getBankName(), shop.getAccountNumber(),
			shop.getAccountHolder(), reservation.getStartsAt(), payment.getDepositPrice(), payment.getDepositDueAt());
	}
}
