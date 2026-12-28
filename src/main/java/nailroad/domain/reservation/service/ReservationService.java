package nailroad.domain.reservation.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.repository.EstimateScheduleRepository;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.event.OpsMessageEvent;
import nailroad.domain.notification.service.NotificationService;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.request.RefundAccountRequest;
import nailroad.domain.reservation.dto.request.ReservationCreateRequest;
import nailroad.domain.reservation.dto.response.ReservationCancelResponse;
import nailroad.domain.reservation.dto.response.ReservationCreateResponse;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.CancelledBy;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationPaymentRepository;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.DesignerRepository;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.exception.CustomException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReservationService {

	/** 고객이 고를 수 있는 시작 시간의 간격(분). 견적서를 확정할 때 검사하는 값과 같아야 하므로 일정에 둔 값을 쓴다. */
	static final int START_TIME_STEP_MINUTES = EstimateSchedule.START_TIME_STEP_MINUTES;
	/** 사장님이 견적을 보낸 뒤 고객이 그 견적으로 예약을 신청할 수 있는 기간 */
	static final Duration PROPOSAL_VALID_DURATION = Duration.ofHours(24);
	/** 고객이 신청한 뒤 사장님이 승인하거나 거절할 수 있는 기간. 지나면 자동 취소 대상이다. */
	static final Duration DECISION_VALID_DURATION = Duration.ofHours(24);
	/** 사장님이 승인한 뒤 고객의 예약금 입금이 확인되어야 하는 기간 */
	static final Duration DEPOSIT_VALID_DURATION = Duration.ofHours(2);
	/** 고객이나 관리자가 취소할 수 있는 예약 상태 */
	private static final Set<ReservationStatus> CANCELLABLE_STATUSES = Set.of(ReservationStatus.REQUESTED,
		ReservationStatus.DEPOSIT_PENDING, ReservationStatus.DEPOSIT_CONFIRMED, ReservationStatus.CONFIRMED);
	/** 자동 취소할 때 화면에 보여줄 사유 */
	static final String DECISION_EXPIRED_REASON = "샵에서 24시간 안에 예약을 승인하지 않아 자동으로 취소되었습니다.";
	static final String DEPOSIT_EXPIRED_REASON = "입금 기한이 지나 자동으로 취소되었습니다.";
	static final String NOT_CONFIRMED_REASON = "시술 시작 전까지 예약이 확정되지 않아 자동으로 취소되었습니다.";
	/** 알림 본문에 넣는 시술 날짜 (예: 10월 29일(수)) */
	private static final DateTimeFormatter NOTIFICATION_DAY_FORMAT =
		DateTimeFormatter.ofPattern("M월 d일(E)", Locale.KOREAN);
	/** 운영팀 메시지에 넣는 일시 (예: 10월 29일(수) 14:00) */
	private static final DateTimeFormatter OPS_DATE_TIME_FORMAT =
		DateTimeFormatter.ofPattern("M월 d일(E) HH:mm", Locale.KOREAN);

	private final UserRepository userRepository;
	private final ReservationRepository reservationRepository;
	private final ReservationPaymentRepository reservationPaymentRepository;
	private final EstimateScheduleRepository estimateScheduleRepository;
	private final ShopRepository shopRepository;
	private final DesignerRepository designerRepository;
	private final NotificationService notificationService;
	private final ApplicationEventPublisher eventPublisher;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;

	@Value("${app.reservation.deposit-price}")
	private int depositPrice;

	/**
	 * 사장님이 제안한 일정 안에서 고객이 고른 시작 시간으로 예약을 신청한다.
	 * 고객은 진행 중인 예약을 하나만 가질 수 있고, 다른 견적들은 사장님이 확정할 때까지 그대로 둔다.
	 * 디자이너의 같은 시간은 먼저 신청한 고객이 차지하고, 그 예약이 거절·취소되면 다시 빈다.
	 */
	@Transactional
	public ReservationCreateResponse request(Long userId, ReservationCreateRequest request) {
		LocalDateTime startsAt = request.startsAt();
		validateStartTimeStep(startsAt);
		// 같은 고객의 신청과 탈퇴를 한 번에 하나씩 처리한다. 동시에 신청해도 진행 중인 예약이 하나만 만들어지고,
		// 탈퇴와 겹쳐도 탈퇴한 회원에게 예약이 남지 않는다. 잠금을 기다린 뒤의 시각으로 판단한다.
		User user = userRepository.findByIdForUpdate(userId)
			.filter(found -> found.getDeletedAt() == null)
			.orElseThrow(() -> new AuthException(AuthErrorCode.USER_NOT_FOUND));
		LocalDateTime now = LocalDateTime.now(clock);
		EstimateSchedule schedule = estimateScheduleRepository.findWithEstimateById(request.estimateScheduleId())
			.filter(found -> found.getEstimateResponse().getEstimate().getUser().getId().equals(userId))
			.orElseThrow(() -> new CustomException(ReservationErrorCode.SCHEDULE_NOT_FOUND));
		EstimateResponse response = schedule.getEstimateResponse();
		if (reservationRepository.existsByEstimateResponseIdAndStatus(response.getId(), ReservationStatus.REJECTED)) {
			throw new CustomException(ReservationErrorCode.REJECTED_PROPOSAL);
		}
		validateProposal(response, now);
		// 당일 예약은 전화로만 받으므로, 내일 이후 날짜만 신청할 수 있다.
		if (!startsAt.toLocalDate().isAfter(now.toLocalDate())) {
			throw new CustomException(ReservationErrorCode.SAME_DAY_NOT_ALLOWED);
		}
		LocalDateTime endsAt = startsAt.plusMinutes(response.getDurationTimes());
		if (startsAt.isBefore(schedule.getStartsAt()) || endsAt.isAfter(schedule.getEndsAt())) {
			throw new CustomException(ReservationErrorCode.OUT_OF_SCHEDULE);
		}
		if (reservationRepository.existsByUser_IdAndStatusIn(userId, ReservationStatus.ACTIVE_STATUSES)) {
			throw new CustomException(ReservationErrorCode.ACTIVE_RESERVATION_EXISTS);
		}
		// 샵 삭제와 겹쳐도 삭제한 샵에 예약이 남지 않게 샵을 잠그고 확인한다.
		shopRepository.findByIdForUpdate(response.getShop().getId())
			.orElseThrow(() -> new CustomException(ReservationErrorCode.NOT_RESERVABLE));
		// 같은 디자이너의 신청도 한 번에 하나씩 처리해, 서로 다른 고객이 동시에 신청해도 겹치는 예약이 하나만 만들어지게 한다.
		// 교착을 피하려고 잠금 순서는 항상 회원 → 샵 → 디자이너로 둔다.
		Long designerId = schedule.getDesigner().getId();
		designerRepository.findByIdForUpdate(designerId);
		if (reservationRepository.existsOverlappingByDesignerId(designerId, ReservationStatus.ACTIVE_STATUSES,
			startsAt, endsAt)) {
			throw new CustomException(ReservationErrorCode.TIME_TAKEN);
		}
		Reservation reservation = reservationRepository.save(Reservation.builder()
			.user(user)
			.estimateSchedule(schedule)
			.status(ReservationStatus.REQUESTED)
			.startsAt(startsAt)
			.endsAt(endsAt)
			.build());
		notifyOwner(reservation, NotificationType.RESERVATION_REQUESTED, "새 예약 신청이 왔어요");
		return new ReservationCreateResponse(reservation.getId());
	}

	/** 사장님이 예약을 승인한다. 예약은 입금 대기가 되고, 고객은 2시간 안에 예약금을 입금해야 한다. 운영팀에는 입금 확인을 요청한다. */
	@Transactional
	public void approve(Long ownerId, Long reservationId) {
		Reservation reservation = findForOwner(ownerId, reservationId, ReservationStatus.REQUESTED);
		LocalDateTime now = LocalDateTime.now(clock);
		validateDecisionWindow(reservation, now);
		LocalDateTime depositDueAt = now.plus(DEPOSIT_VALID_DURATION);
		reservation.approve();
		reservationPaymentRepository.save(ReservationPayment.builder()
			.reservation(reservation)
			.depositPrice(depositPrice)
			.depositDueAt(depositDueAt)
			.build());
		notifyCustomer(reservation, NotificationType.RESERVATION_DEPOSIT_PENDING, "예약 신청이 승인됐어요. 예약금을 입금해 주세요.");
		notifyOpsOfDeposit(reservation, depositDueAt);
	}

	/** 사장님이 예약을 거절한다. 사유는 선택이다. 거절한 견적은 고객이 다시 고를 수 없으므로 함께 거절로 바꾼다. */
	@Transactional
	public void reject(Long ownerId, Long reservationId, String reason) {
		Reservation reservation = findForOwner(ownerId, reservationId, ReservationStatus.REQUESTED);
		validateDecisionWindow(reservation, LocalDateTime.now(clock));
		reservation.reject(StringUtils.hasText(reason) ? reason.strip() : null);
		reservation.getEstimateSchedule().getEstimateResponse().declineProposal();
		notifyCustomer(reservation, NotificationType.RESERVATION_REJECTED, "예약 신청이 수락되지 않았어요");
	}

	/**
	 * 관리자가 고객의 예약금 입금을 확인하고 사장님께 송금했다. 예약은 송금 완료가 되고, 수수료와 정산액을 함께 기록한다.
	 * 입금 기한이 지났으면 자동 취소 전이라도 확인할 수 없다.
	 */
	@Transactional
	public void confirmDeposit(Long reservationId) {
		Reservation reservation = findForAdmin(reservationId);
		requireStatus(reservation, ReservationStatus.DEPOSIT_PENDING);
		ReservationPayment payment = reservationPaymentRepository.findById(reservationId).orElseThrow();
		LocalDateTime now = LocalDateTime.now(clock);
		if (!now.isBefore(payment.getDepositDueAt())) {
			throw new CustomException(ReservationErrorCode.DEPOSIT_EXPIRED);
		}
		payment.verifyDeposit(shopOf(reservation).payoutFee(), now);
		reservation.confirmDeposit();
		notifyCustomer(reservation, NotificationType.RESERVATION_DEPOSIT_CONFIRMED, "예약금 입금이 확인됐어요");
		notifyOwner(reservation, NotificationType.RESERVATION_DEPOSIT_CONFIRMED, "예약금 입금을 확인해 주세요");
	}

	/**
	 * 사장님이 예약금을 받은 것을 확인하고 예약을 최종 확정한다. 시술이 시작되기 전까지만 확정할 수 있다.
	 * 확정하면 고객의 다른 진행 중인 견적 요청과 제안을 모두 닫는다. 나중에 예약이 취소되어도 되살리지 않는다.
	 */
	@Transactional
	public void confirm(Long ownerId, Long reservationId) {
		Reservation reservation = findForOwner(ownerId, reservationId, ReservationStatus.DEPOSIT_CONFIRMED);
		LocalDateTime now = LocalDateTime.now(clock);
		if (!now.isBefore(reservation.getStartsAt())) {
			throw new CustomException(ReservationErrorCode.CONFIRM_EXPIRED);
		}
		reservation.confirm(now);
		reservationRepository.closeOtherEstimateResponses(reservation.getUser().getId(),
			reservation.getEstimateSchedule().getEstimateResponse().getId());
		notifyCustomer(reservation, NotificationType.RESERVATION_CONFIRMED, "예약이 확정되었어요!");
	}

	/**
	 * 고객이 시술 시작 전까지 예약을 취소한다. 취소 사유는 받지 않는다.
	 * 환불 대상이면 환불 계좌를 함께 받는다. 환불되는 줄 알고 취소하지 않도록, 환불 대상이 아닌데 계좌를 보내면 거부한다.
	 */
	@Transactional
	public ReservationCancelResponse cancel(Long userId, Long reservationId, RefundAccountRequest refundAccount) {
		Reservation reservation = reservationRepository.findByIdAndUser_Id(reservationId, userId)
			.orElseThrow(() -> new CustomException(ReservationErrorCode.RESERVATION_NOT_FOUND));
		LocalDateTime now = LocalDateTime.now(clock);
		validateCancellable(reservation, now);
		boolean refundable = reservation.isRefundable(now);
		if (refundable && refundAccount == null) {
			throw new CustomException(ReservationErrorCode.REFUND_ACCOUNT_REQUIRED);
		}
		if (!refundable && refundAccount != null) {
			throw new CustomException(ReservationErrorCode.NOT_REFUNDABLE);
		}
		if (refundable) {
			reservationPaymentRepository.findById(reservationId).orElseThrow().registerRefundAccount(
				refundAccount.bankName(), refundAccount.accountNumber(), refundAccount.accountHolder());
		}
		reservation.cancel(ReservationStatus.CANCELLED, CancelledBy.CUSTOMER, null, now);
		notifyOwner(reservation, NotificationType.RESERVATION_CANCELLED, "예약이 취소되었어요");
		return new ReservationCancelResponse(reservation.getId(), refundable);
	}

	/** 관리자가 시술 시작 전까지 예약을 취소하고 고객과 사장님 모두에게 알린다. 사유는 선택이다. */
	@Transactional
	public void cancelByAdmin(Long reservationId, String reason) {
		Reservation reservation = findForAdmin(reservationId);
		LocalDateTime now = LocalDateTime.now(clock);
		validateCancellable(reservation, now);
		reservation.cancel(ReservationStatus.CANCELLED, CancelledBy.ADMIN,
			StringUtils.hasText(reason) ? reason.strip() : null, now);
		notifyCancelled(reservation);
	}

	/**
	 * 관리자가 고객에게 예약금을 돌려준 뒤 환불 완료로 기록하고 고객에게 알린다.
	 * 입금 대기 중 취소된 예약도 처리할 수 있다. 두 명이 동시에 눌러도 한 번만 기록된다.
	 */
	@Transactional
	public void completeRefund(Long reservationId) {
		Reservation reservation = findForAdmin(reservationId);
		reservationPaymentRepository.findUnrefunded(reservationId)
			.orElseThrow(() -> new CustomException(ReservationErrorCode.NOT_REFUNDABLE))
			.completeRefund(LocalDateTime.now(clock));
		notifyCustomer(reservation, NotificationType.REFUND_COMPLETED, "예약금 환불이 완료됐어요");
	}

	/**
	 * 기한이 지난 예약을 자동으로 취소하고, 시술이 끝난 확정 예약을 시술 완료로 바꾼다.
	 * 승인·입금 기한을 먼저 처리해, 두 기한이 함께 지났으면 먼저 지난 단계의 사유로 취소한다.
	 * 한 건이 실패해도 나머지는 처리하도록 예약마다 트랜잭션을 나눈다. 실패한 예약은 다음 실행 때 다시 시도한다.
	 */
	public void processOverdue() {
		LocalDateTime now = LocalDateTime.now(clock);
		int undecided = processEach(
			reservationRepository.findIdsRequestedBefore(ReservationStatus.REQUESTED,
				now.minus(DECISION_VALID_DURATION)),
			Set.of(ReservationStatus.REQUESTED),
			reservation -> cancelBySystem(reservation, ReservationStatus.CANCELLED, DECISION_EXPIRED_REASON, now));
		int unpaid = processEach(
			reservationRepository.findIdsDepositOverdue(ReservationStatus.DEPOSIT_PENDING, now),
			Set.of(ReservationStatus.DEPOSIT_PENDING),
			reservation -> cancelBySystem(reservation, ReservationStatus.CANCELLED_UNPAID, DEPOSIT_EXPIRED_REASON,
				now));
		int unconfirmed = processEach(
			reservationRepository.findIdsStarted(ReservationStatus.UNCONFIRMED_STATUSES, now),
			ReservationStatus.UNCONFIRMED_STATUSES,
			reservation -> cancelBySystem(reservation, ReservationStatus.CANCELLED, NOT_CONFIRMED_REASON, now));
		int completed = processEach(
			reservationRepository.findIdsEnded(ReservationStatus.SCHEDULED_STATUSES, now),
			ReservationStatus.SCHEDULED_STATUSES, Reservation::complete);
		if (undecided + unpaid + unconfirmed + completed > 0) {
			log.info("예약 자동 처리: 미승인 취소 {}건, 미입금 취소 {}건, 미확정 취소 {}건, 시술 완료 {}건",
				undecided, unpaid, unconfirmed, completed);
		}
	}

	/**
	 * 예약을 하나씩 잠그고 처리한 뒤, 처리한 건수를 돌려준다.
	 * 조회한 뒤 사장님이나 관리자가 먼저 처리해 상태가 바뀐 예약은 건너뛴다.
	 */
	private int processEach(List<Long> reservationIds, Set<ReservationStatus> statuses, Consumer<Reservation> action) {
		int processed = 0;
		for (Long reservationId : reservationIds) {
			try {
				boolean done = transactionTemplate.execute(status -> {
					Optional<Reservation> target = reservationRepository.findByIdForUpdate(reservationId)
						.filter(reservation -> statuses.contains(reservation.getStatus()));
					target.ifPresent(action);
					return target.isPresent();
				});
				processed += done ? 1 : 0;
			} catch (RuntimeException exception) {
				log.error("예약 자동 처리에 실패했습니다. reservationId={}", reservationId, exception);
			}
		}
		return processed;
	}

	/**
	 * 내일 시술이 시작되는 확정 예약의 고객에게 알린다.
	 * 하루에 한 번만 실행되므로, 한 건이 실패해도 나머지는 보내도록 트랜잭션을 묶지 않고 알림마다 따로 저장한다.
	 */
	public void remindTomorrow() {
		LocalDateTime tomorrow = LocalDate.now(clock).plusDays(1).atStartOfDay();
		reservationRepository.findStartingBetween(ReservationStatus.SCHEDULED_STATUSES, tomorrow, tomorrow.plusDays(1))
			.forEach(reservation -> {
				try {
					notifyCustomer(reservation, NotificationType.RESERVATION_REMINDER, "내일 네일 예약이 있어요");
				} catch (RuntimeException exception) {
					log.error("시술 전날 알림 저장에 실패했습니다. reservationId={}", reservation.getId(), exception);
				}
			});
	}

	/** 시스템이 사유와 함께 예약을 취소하고 고객과 사장님 모두에게 알린다. */
	private void cancelBySystem(Reservation reservation, ReservationStatus cancelledStatus, String reason,
		LocalDateTime now) {
		reservation.cancel(cancelledStatus, CancelledBy.SYSTEM, reason, now);
		notifyCancelled(reservation);
	}

	/** 취소할 수 있는 상태이고 시술이 시작되기 전인지 확인한다. */
	private void validateCancellable(Reservation reservation, LocalDateTime now) {
		if (!CANCELLABLE_STATUSES.contains(reservation.getStatus())) {
			throw new CustomException(ReservationErrorCode.INVALID_STATUS);
		}
		if (!now.isBefore(reservation.getStartsAt())) {
			throw new CustomException(ReservationErrorCode.CANCEL_EXPIRED);
		}
	}

	/** 예약이 취소된 것을 고객과 사장님 모두에게 알린다. */
	private void notifyCancelled(Reservation reservation) {
		notifyCustomer(reservation, NotificationType.RESERVATION_CANCELLED, "예약이 취소되었어요");
		notifyOwner(reservation, NotificationType.RESERVATION_CANCELLED, "예약이 취소되었어요");
	}

	/** 고객에게 샵 이름과 시술 날짜를 담아 알린다. */
	private void notifyCustomer(Reservation reservation, NotificationType type, String title) {
		notificationService.notify(reservation.getUser().getId(), type, title,
			shopOf(reservation).getShopName() + " " + notificationDay(reservation), reservation.getId());
	}

	/** 사장님에게 고객 이름과 시술 날짜를 담아 알린다. */
	private void notifyOwner(Reservation reservation, NotificationType type, String title) {
		notificationService.notify(shopOf(reservation).getUser().getId(), type, title,
			reservation.getUser().getCustomerDisplayName() + " " + notificationDay(reservation),
			reservation.getId());
	}

	/** 입금 기한 안에 고객의 입금을 확인하도록 운영팀에 알린다. */
	private void notifyOpsOfDeposit(Reservation reservation, LocalDateTime depositDueAt) {
		// <t:초:R>은 디스코드가 "2시간 후"처럼 남은 시간으로 바꿔 보여주고 계속 갱신한다.
		String remainingTime = "<t:%d:R>".formatted(depositDueAt.atZone(clock.getZone()).toEpochSecond());
		eventPublisher.publishEvent(OpsMessageEvent.depositCheckRequired(reservation.getId(),
			shopOf(reservation).getShopName(), reservation.getStartsAt().format(OPS_DATE_TIME_FORMAT),
			depositDueAt.format(OPS_DATE_TIME_FORMAT) + " " + remainingTime));
	}

	private Shop shopOf(Reservation reservation) {
		return reservation.getEstimateSchedule().getEstimateResponse().getShop();
	}

	private String notificationDay(Reservation reservation) {
		return reservation.getStartsAt().format(NOTIFICATION_DAY_FORMAT);
	}

	private void validateStartTimeStep(LocalDateTime startsAt) {
		if (startsAt.getMinute() % START_TIME_STEP_MINUTES != 0 || startsAt.getSecond() != 0
			|| startsAt.getNano() != 0) {
			throw new CustomException(ReservationErrorCode.INVALID_START_TIME);
		}
	}

	/** 관리자가 처리할 예약을 잠그고 조회한다. */
	private Reservation findForAdmin(Long reservationId) {
		return reservationRepository.findByIdForUpdate(reservationId)
			.orElseThrow(() -> new CustomException(ReservationErrorCode.RESERVATION_NOT_FOUND));
	}

	/** 내 샵의 해당 상태인 예약을 잠그고 가져온다. 같은 예약을 동시에 처리해도 한 번만 반영된다. */
	private Reservation findForOwner(Long ownerId, Long reservationId, ReservationStatus expectedStatus) {
		Reservation reservation = reservationRepository.findOwnerReservationForUpdate(ownerId, reservationId)
			.orElseThrow(() -> new CustomException(ReservationErrorCode.RESERVATION_NOT_FOUND));
		requireStatus(reservation, expectedStatus);
		return reservation;
	}

	private void requireStatus(Reservation reservation, ReservationStatus expectedStatus) {
		if (reservation.getStatus() != expectedStatus) {
			throw new CustomException(ReservationErrorCode.INVALID_STATUS);
		}
	}

	/**
	 * 신청 후 24시간이 지났거나 시술이 시작됐으면 처리할 수 없다.
	 * 잠금을 기다리는 동안 기한이 지날 수 있으므로, now는 잠금을 얻은 뒤에 읽은 시각이어야 한다.
	 */
	private void validateDecisionWindow(Reservation reservation, LocalDateTime now) {
		if (!now.isBefore(reservation.getCreatedAt().plus(DECISION_VALID_DURATION))
			|| !now.isBefore(reservation.getStartsAt())) {
			throw new CustomException(ReservationErrorCode.DECISION_EXPIRED);
		}
	}

	/** 사장님이 보낸 견적(PROPOSED)이고, 보낸 지 24시간이 지나지 않았는지 확인한다. */
	private void validateProposal(EstimateResponse response, LocalDateTime now) {
		if (response.getStatus() != EstimateResponseStatus.PROPOSED || response.getDurationTimes() == null
			|| response.getRespondedAt() == null) {
			throw new CustomException(ReservationErrorCode.NOT_RESERVABLE);
		}
		if (!now.isBefore(response.getRespondedAt().plus(PROPOSAL_VALID_DURATION))) {
			throw new CustomException(ReservationErrorCode.PROPOSAL_EXPIRED);
		}
	}
}
