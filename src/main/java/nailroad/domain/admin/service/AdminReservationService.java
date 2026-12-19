package nailroad.domain.admin.service;

import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.AdminReservationQueryResponse.DepositItem;
import nailroad.domain.admin.dto.AdminReservationQueryResponse.RefundItem;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.CancelledBy;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationPaymentRepository;
import nailroad.domain.shop.entity.Shop;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자가 사장님께 송금할 예약금과 고객에게 환불할 예약금을, 처리를 마친 내역과 함께 조회한다. */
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

	/** 환불 대기를 먼저 취소한 순으로, 그 뒤에 환불 완료를 최근 환불순으로 보여준다. */
	public List<RefundItem> getRefundList() {
		return Stream.concat(reservationPaymentRepository.findAllPendingRefunds().stream(),
				reservationPaymentRepository.findAllRefunded().stream())
			.map(this::toRefundItem)
			.toList();
	}

	private RefundItem toRefundItem(ReservationPayment payment) {
		Reservation reservation = payment.getReservation();
		boolean byCustomer = reservation.getCancelledBy() == CancelledBy.CUSTOMER;
		return new RefundItem(reservation.getId(), reservation.getUser().getName(), reservation.getUser().getPhone(),
			reservation.getEstimateSchedule().getEstimateResponse().getShop().getShopName(),
			reservation.getConfirmedAt() != null, reservation.getStartsAt(), reservation.getCancelledAt(),
			byCustomer ? "고객 개인 사정" : reservation.getCancelReason(), refundBasis(payment, byCustomer),
			payment.getDepositPrice(), payment.getRefundBankName(), payment.getRefundAccountNumber(),
			payment.getRefundAccountHolder(), payment.getRefundedAt());
	}

	private String refundBasis(ReservationPayment payment, boolean byCustomer) {
		if (payment.getDepositVerifiedAt() == null) {
			return "입금 확인 전 취소";
		}
		return byCustomer ? "시술 2일 전까지 취소" : "전액 환불";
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
