package nailroad.domain.reservation.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.repository.EstimateScheduleRepository;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.request.ReservationCreateRequest;
import nailroad.domain.reservation.dto.response.ReservationCreateResponse;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.repository.DesignerRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReservationService {

	/** 고객이 고를 수 있는 시작 시간의 간격(분). 견적 상세의 시간 칩 간격과 같다. */
	static final int START_TIME_STEP_MINUTES = 30;
	/** 사장님이 견적을 보낸 뒤 고객이 그 견적으로 예약을 신청할 수 있는 기간 */
	static final Duration PROPOSAL_VALID_DURATION = Duration.ofHours(24);

	private final UserRepository userRepository;
	private final ReservationRepository reservationRepository;
	private final EstimateScheduleRepository estimateScheduleRepository;
	private final DesignerRepository designerRepository;
	private final Clock clock;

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
		validateProposal(response, now);
		// 당일 예약은 전화로만 받으므로, 내일 이후 날짜만 신청할 수 있다.
		if (!startsAt.toLocalDate().isAfter(now.toLocalDate())) {
			throw new CustomException(ReservationErrorCode.SAME_DAY_NOT_ALLOWED);
		}
		LocalDateTime endsAt = startsAt.plusMinutes(response.getDurationTimes());
		if (startsAt.isBefore(schedule.getStartsAt()) || endsAt.isAfter(schedule.getEndsAt())) {
			throw new CustomException(ReservationErrorCode.OUT_OF_SCHEDULE);
		}
		if (reservationRepository.existsByEstimateResponseIdAndStatus(response.getId(), ReservationStatus.REJECTED)) {
			throw new CustomException(ReservationErrorCode.REJECTED_PROPOSAL);
		}
		if (reservationRepository.existsActiveByUserId(userId, ReservationStatus.IN_PROGRESS_STATUSES,
			ReservationStatus.SCHEDULED_STATUSES, now)) {
			throw new CustomException(ReservationErrorCode.ACTIVE_RESERVATION_EXISTS);
		}
		// 같은 디자이너의 신청도 한 번에 하나씩 처리해, 서로 다른 고객이 동시에 신청해도 겹치는 예약이 하나만 만들어지게 한다.
		// 교착을 피하려고 잠금 순서는 항상 회원 → 디자이너로 둔다.
		Long designerId = schedule.getDesigner().getId();
		designerRepository.findByIdForUpdate(designerId);
		if (reservationRepository.existsOverlappingByDesignerId(designerId, ReservationStatus.TIME_OCCUPYING_STATUSES,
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
		return new ReservationCreateResponse(reservation.getId());
	}

	private void validateStartTimeStep(LocalDateTime startsAt) {
		if (startsAt.getMinute() % START_TIME_STEP_MINUTES != 0 || startsAt.getSecond() != 0
			|| startsAt.getNano() != 0) {
			throw new CustomException(ReservationErrorCode.INVALID_START_TIME);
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
