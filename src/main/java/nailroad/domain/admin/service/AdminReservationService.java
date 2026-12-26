package nailroad.domain.admin.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.DepositItem;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.Payment;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.RefundItem;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.ReservationDetail;
import nailroad.domain.admin.dto.response.AdminReservationQueryResponse.ReservationItem;
import nailroad.domain.admin.enums.AdminReservationTab;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.CancelledBy;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationPaymentRepository;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.entity.Shop;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자가 사장님께 송금할 예약금과 고객에게 환불할 예약금을, 처리를 마친 내역과 함께 조회한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminReservationService {

	/** 입금 대기 중 취소된 예약을 환불 목록에 보여주는 기간. 입금하지 않은 예약이 계속 쌓이지 않게 한다. */
	private static final int UNVERIFIED_CANCEL_DAYS = 30;
	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;

	private final ReservationRepository reservationRepository;
	private final ReservationPaymentRepository reservationPaymentRepository;
	private final CloudFrontImageUrlService imageUrlService;
	private final Clock clock;

	/** 입금 대기를 입금 기한이 가까운 순으로 먼저, 그 뒤에 확인 완료를 최근 송금순으로 보여준다. */
	public List<DepositItem> getDepositList() {
		return Stream.concat(
				reservationPaymentRepository.findAllByReservationStatus(ReservationStatus.DEPOSIT_PENDING).stream(),
				reservationPaymentRepository.findAllPaid().stream())
			.map(this::toItem)
			.toList();
	}

	/** 환불 대기, 입금 확인 필요(입금 대기 중 취소), 환불 완료 순으로 보여준다. */
	public List<RefundItem> getRefundList() {
		return Stream.of(reservationPaymentRepository.findAllPendingRefunds(),
				reservationPaymentRepository.findAllUnverifiedCancels(
					LocalDateTime.now(clock).minusDays(UNVERIFIED_CANCEL_DAYS)),
				reservationPaymentRepository.findAllRefunded())
			.flatMap(List::stream)
			.map(this::toRefundItem)
			.toList();
	}

	private RefundItem toRefundItem(ReservationPayment payment) {
		Reservation reservation = payment.getReservation();
		boolean byCustomer = reservation.getCancelledBy() == CancelledBy.CUSTOMER;
		boolean depositVerified = payment.getDepositVerifiedAt() != null;
		return new RefundItem(reservation.getId(), reservation.getUser().getName(), reservation.getUser().getPhone(),
			reservation.getEstimateSchedule().getEstimateResponse().getShop().getShopName(),
			reservation.getConfirmedAt() != null, reservation.getStartsAt(), reservation.getCancelledAt(),
			byCustomer ? "고객 개인 사정" : reservation.getCancelReason(), refundBasis(depositVerified, byCustomer),
			depositVerified, payment.getDepositPrice(), payment.getDepositPrice(), payment.getRefundBankName(),
			payment.getRefundAccountNumber(), payment.getRefundAccountHolder(), payment.getRefundedAt());
	}

	private String refundBasis(boolean depositVerified, boolean byCustomer) {
		if (!depositVerified) {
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

	/** 모든 예약을 최근에 신청한 순서로 본다. 탭을 비우면 모든 상태다. */
	public ListResponse getList(AdminReservationTab tab, Long cursor, Integer size) {
		int pageSize = Objects.requireNonNullElse(size, DEFAULT_PAGE_SIZE);
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE || (cursor != null && cursor < 1)) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		Slice<Reservation> page = reservationRepository.findAdminPage(
			tab == null ? EnumSet.allOf(ReservationStatus.class) : tab.statuses(),
			Objects.requireNonNullElse(cursor, Long.MAX_VALUE), PageRequest.ofSize(pageSize));
		List<ReservationItem> items = page.stream().map(AdminReservationService::toReservationItem).toList();
		Long nextCursor = page.hasNext() ? items.getLast().reservationId() : null;
		return new ListResponse(items, pageSize, page.hasNext(), nextCursor);
	}

	private static ReservationItem toReservationItem(Reservation reservation) {
		EstimateResponse response = reservation.getEstimateSchedule().getEstimateResponse();
		return new ReservationItem(reservation.getId(), reservation.getUser().getName(),
			response.getShop().getShopName(), reservation.getStartsAt(), response.getPrice(), reservation.getStatus());
	}

	/** 예약금 기록은 사장님이 예약을 승인할 때 생기므로, 그 전에 끝난 예약은 입금, 송금 항목이 비어 있다. */
	public ReservationDetail getDetail(Long reservationId) {
		Reservation reservation = reservationRepository.findAdminDetail(reservationId)
			.orElseThrow(() -> new CustomException(ReservationErrorCode.RESERVATION_NOT_FOUND));
		EstimateSchedule schedule = reservation.getEstimateSchedule();
		EstimateResponse response = schedule.getEstimateResponse();
		Estimate estimate = response.getEstimate();
		Shop shop = response.getShop();
		Payment payment = reservationPaymentRepository.findById(reservationId)
			.map(found -> new Payment(found.getDepositVerifiedAt(), found.getFeePrice(), found.getPaymentPrice(),
				found.getPaidAt()))
			.orElse(null);
		return new ReservationDetail(reservation.getId(), reservation.getStatus(), reservation.getUser().getName(),
			reservation.getUser().getPhone(), shop.getShopName(), shop.getShopPhone(),
			schedule.getDesigner().getName(), reservation.getStartsAt(), response.getPrice(),
			response.getDurationTimes(), estimate.getId(), imageUrlService.readUrl(estimate.getEstimateImageUrl()),
			estimate.getExtensionRequired(), estimate.getExtensionCount(), estimate.getRemovalType(),
			estimate.getRemovalItems(), estimate.getCustomerRequest(), payment, reservation.getCancelledBy(),
			reservation.getCancelReason(), reservation.getRejectReason());
	}
}
