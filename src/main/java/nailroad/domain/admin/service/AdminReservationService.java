package nailroad.domain.admin.service;

import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.AdminReservationQueryResponse.DepositItem;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationPaymentRepository;
import nailroad.domain.shop.entity.Shop;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자가 예약금 입금을 확인하고 사장님께 송금할 예약과, 송금을 마친 예약을 조회한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminReservationService {

	private final ReservationPaymentRepository reservationPaymentRepository;

	/** 입금 대기를 입금 기한이 가까운 순으로 먼저, 그 뒤에 확인 완료를 최근 송금순으로 보여준다. */
	public List<DepositItem> getDepositList() {
		return Stream.concat(
				reservationPaymentRepository.findAllByReservationStatus(ReservationStatus.DEPOSIT_PENDING).stream(),
				reservationPaymentRepository.findAllPaid().stream())
			.map(this::toItem)
			.toList();
	}

	/** 입금 대기는 송금할 때 뺄 수수료를, 확인 완료는 기록된 수수료를 보여준다. */
	private DepositItem toItem(ReservationPayment payment) {
		Reservation reservation = payment.getReservation();
		Shop shop = reservation.getEstimateSchedule().getEstimateResponse().getShop();
		int fee = payment.getPaidAt() == null ? shop.payoutFee() : payment.getFeePrice();
		return new DepositItem(reservation.getId(), reservation.getUser().getName(),
			shop.getShopName(), shop.isEarlyPartner(), shop.getBankName(), shop.getAccountNumber(),
			shop.getAccountHolder(), reservation.getStartsAt(), payment.getDepositPrice(), payment.getDepositDueAt(),
			fee, payment.getDepositPrice() - fee, payment.getPaidAt());
	}
}
