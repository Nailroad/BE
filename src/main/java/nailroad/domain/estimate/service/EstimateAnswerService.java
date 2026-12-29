package nailroad.domain.estimate.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import nailroad.domain.estimate.code.EstimateErrorCode;
import nailroad.domain.estimate.dto.EstimateProposalRequest;
import nailroad.domain.estimate.dto.EstimateProposalRequest.Schedule;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.SlotTimeType;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.estimate.repository.EstimateScheduleRepository;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.service.NotificationService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.Shop.DayHours;
import nailroad.domain.shop.repository.DesignerRepository;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 사장님이 받은 견적 요청에 견적서를 보내거나(견적 전달) 시술 불가로 거절한다. */
@Service
@RequiredArgsConstructor
@Transactional
public class EstimateAnswerService {

	/** 시간 지정 일정은 1시간 단위로 고른다(디자인의 타임바 한 칸). */
	private static final int RANGE_STEP_MINUTES = 60;

	private final EstimateResponseRepository estimateResponseRepository;
	private final EstimateScheduleRepository estimateScheduleRepository;
	private final ShopRepository shopRepository;
	private final DesignerRepository designerRepository;
	private final NotificationService notificationService;
	private final Clock clock;

	/**
	 * 견적서를 보낸다. 고객 희망 날짜 중 가능한 날짜만 골라, 날짜마다 시간 무관 하나 또는 겹치지 않는 시간 지정 여러 개와
	 * 디자이너 한 명을 정한다. 디자이너가 날짜마다 한 명인지는 화면에서 정하고 여기서는 검사하지 않는다.
	 * 시간 무관이면 그날 영업시간 전체를, 시간 지정이면 영업시간 안의 고른 시간을 예약 가능 일정으로 저장한다.
	 */
	public void propose(Long userId, Long shopId, Long estimateResponseId, EstimateProposalRequest request) {
		Shop shop = requireOwnedShop(userId, shopId);
		EstimateResponse response = findAnswerable(shopId, estimateResponseId);
		LocalDateTime now = LocalDateTime.now(clock);
		Estimate estimate = response.getEstimate();

		Set<LocalDate> requestedDates = new HashSet<>();
		estimate.getPreferredSlots().stream().map(PreferredSlot::date).forEach(requestedDates::add);
		Map<Long, Designer> designers = new HashMap<>();
		List<EstimateSchedule> schedules = request.schedules().stream()
			.map(schedule -> {
				validateDate(schedule.date(), requestedDates, now);
				LocalTime[] window = window(shop, schedule);
				Designer designer = designers.computeIfAbsent(schedule.designerId(), id ->
					designerRepository.findByIdAndShop_Id(id, shopId)
						.orElseThrow(() -> new CustomException(EstimateErrorCode.DESIGNER_NOT_FOUND)));
				EstimateSchedule saved = EstimateSchedule.builder()
					.estimateResponse(response)
					.designer(designer)
					.startsAt(schedule.date().atTime(window[0]))
					.endsAt(endsAt(schedule.date(), window[1]))
					.timeType(schedule.timeType())
					.build();
				// 견적서는 보낸 뒤 고칠 수 없으므로, 예약 신청이 받아주는 시작 시각(30분 단위)이
				// 하나라도 있는 일정만 보낸다. 예: 영업 10:10~11:20에 60분이면 10:30 시작은 11:30에 끝나 넣을 수 없다.
				if (saved.startTimes(request.durationMinutes()).isEmpty()) {
					throw new CustomException(EstimateErrorCode.SCHEDULE_TOO_SHORT);
				}
				return saved;
			})
			.toList();
		validateNoOverlap(schedules);

		response.propose(request.price(), request.durationMinutes(), null, now);
		estimateScheduleRepository.saveAll(schedules);
		notificationService.notify(estimate.getUser().getId(), NotificationType.ESTIMATE_PROPOSED,
			"견적서가 도착했어요", shop.getShopName() + "에서 견적서를 보냈어요. 일정을 골라 예약을 신청해 주세요.",
			estimate.getId());
	}

	/**
	 * 시술 불가로 거절한다. 알림에는 거절 사실만 담고,
	 * 사유는 알림의 견적 ID로 여는 고객 견적 상세(GET /api/v1/estimates/{estimateId})의 declineReason으로 보여준다.
	 */
	public void decline(Long userId, Long shopId, Long estimateResponseId, String reason) {
		Shop shop = requireOwnedShop(userId, shopId);
		EstimateResponse response = findAnswerable(shopId, estimateResponseId);
		response.decline(reason.strip(), LocalDateTime.now(clock));
		Estimate estimate = response.getEstimate();
		notificationService.notify(estimate.getUser().getId(), NotificationType.ESTIMATE_DECLINED,
			"견적 요청에 답변이 왔어요", shop.getShopName() + "에서 시술이 어렵다고 답했어요.", estimate.getId());
	}

	private Shop requireOwnedShop(Long userId, Long shopId) {
		Shop shop = shopRepository.findByIdAndDeletedAtIsNull(shopId)
			.orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
		if (!userId.equals(shop.getUser().getId())) {
			throw new CustomException(ShopErrorCode.NOT_OWNER);
		}
		return shop;
	}

	/** 잠근 뒤의 상태로 판단해, 동시에 두 번 답해도 한 번만 반영된다. */
	private EstimateResponse findAnswerable(Long shopId, Long estimateResponseId) {
		EstimateResponse response = estimateResponseRepository.findShopResponseForUpdate(estimateResponseId, shopId)
			.orElseThrow(() -> new CustomException(EstimateErrorCode.NOT_FOUND));
		if (!response.isAnswerable(LocalDateTime.now(clock))) {
			throw new CustomException(EstimateErrorCode.NOT_ANSWERABLE);
		}
		return response;
	}

	/** 고객 희망 날짜 중 하나이고, 내일 이후여야 한다(당일 예약은 전화로만 받는다). */
	private static void validateDate(LocalDate date, Set<LocalDate> requestedDates, LocalDateTime now) {
		if (!requestedDates.contains(date)) {
			throw new CustomException(EstimateErrorCode.PROPOSAL_DATE_NOT_REQUESTED);
		}
		if (!date.isAfter(now.toLocalDate())) {
			throw new CustomException(EstimateErrorCode.PROPOSAL_DATE_PASSED);
		}
	}

	/** 시간 무관은 그날 영업시간 전체라서, 같은 날짜의 다른 일정과 항상 겹친다. */
	private static void validateNoOverlap(List<EstimateSchedule> schedules) {
		for (int i = 0; i < schedules.size(); i++) {
			if (schedules.subList(0, i).stream().anyMatch(schedules.get(i)::overlaps)) {
				throw new CustomException(EstimateErrorCode.OVERLAPPING_SLOT);
			}
		}
	}

	/**
	 * 예약 가능 구간 [시작, 종료]. 시간 무관이면 그날 영업시간 전체, 시간 지정이면 영업시간 안의 1시간 단위 구간이다.
	 * 자정을 넘기는 영업은 희망 일정 검사와 같게 그날 자정까지로 본다(종료 시각 LocalTime.MAX).
	 */
	private static LocalTime[] window(Shop shop, Schedule schedule) {
		DayHours hours = shop.getBusinessHour().get(schedule.date().getDayOfWeek());
		if (hours == null || Boolean.TRUE.equals(hours.closed()) || hours.opensAt() == null
				|| hours.closesAt() == null) {
			throw new CustomException(EstimateErrorCode.OUTSIDE_BUSINESS_HOURS);
		}
		LocalTime opensAt = hours.opensAt();
		LocalTime closesAt = hours.closesAt().isAfter(opensAt) ? hours.closesAt() : LocalTime.MAX;
		if (schedule.timeType() == SlotTimeType.ANY) {
			return new LocalTime[] {opensAt, closesAt};
		}
		if (!onStep(schedule.startTime()) || !onStep(schedule.endTime())) {
			throw new CustomException(EstimateErrorCode.INVALID_SLOT_TIME);
		}
		if (schedule.startTime().isBefore(opensAt) || schedule.endTime().isAfter(closesAt)) {
			throw new CustomException(EstimateErrorCode.OUTSIDE_BUSINESS_HOURS);
		}
		return new LocalTime[] {schedule.startTime(), schedule.endTime()};
	}

	private static boolean onStep(LocalTime time) {
		return time.getSecond() == 0 && time.getNano() == 0
			&& (time.getHour() * 60 + time.getMinute()) % RANGE_STEP_MINUTES == 0;
	}

	/** 자정까지 영업이면 다음 날 00:00을 종료 시각으로 저장한다. */
	private static LocalDateTime endsAt(LocalDate date, LocalTime end) {
		return end.equals(LocalTime.MAX) ? date.plusDays(1).atStartOfDay() : date.atTime(end);
	}
}
