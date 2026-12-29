package nailroad.domain.estimate.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import nailroad.domain.estimate.code.EstimateErrorCode;
import nailroad.domain.estimate.dto.EstimateProposalRequest;
import nailroad.domain.estimate.dto.EstimateProposalRequest.Schedule;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalType;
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
import nailroad.domain.user.entity.User;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class EstimateAnswerServiceTest {

	private static final long OWNER_ID = 8L;
	private static final long CUSTOMER_ID = 30L;
	private static final long SHOP_ID = 3L;
	private static final long RESPONSE_ID = 11L;
	private static final long ESTIMATE_ID = 1011L;
	private static final long DESIGNER_ID = 5L;
	/** 2026-12-01 (화) 15:00 */
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 0);
	private static final LocalDate TODAY = NOW.toLocalDate();
	/** 목요일 */
	private static final LocalDate THU = TODAY.plusDays(2);
	/** 토요일 */
	private static final LocalDate SAT = TODAY.plusDays(4);
	/** 일요일 (휴무) */
	private static final LocalDate SUN = TODAY.plusDays(5);

	private final EstimateResponseRepository responseRepository = mock(EstimateResponseRepository.class);
	private final EstimateScheduleRepository scheduleRepository = mock(EstimateScheduleRepository.class);
	private final ShopRepository shopRepository = mock(ShopRepository.class);
	private final DesignerRepository designerRepository = mock(DesignerRepository.class);
	private final NotificationService notificationService = mock(NotificationService.class);
	private final Clock clock = Clock.fixed(NOW.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
	private final EstimateAnswerService service = new EstimateAnswerService(responseRepository, scheduleRepository,
		shopRepository, designerRepository, notificationService, clock);

	private final Shop shop = mock(Shop.class);
	private final Designer designer = mock(Designer.class);
	private EstimateResponse response;

	@BeforeEach
	void setUp() {
		User owner = mock(User.class);
		when(owner.getId()).thenReturn(OWNER_ID);
		when(shop.getUser()).thenReturn(owner);
		when(shop.getShopName()).thenReturn("네일로드");
		Map<DayOfWeek, DayHours> hours = new EnumMap<>(DayOfWeek.class);
		for (DayOfWeek day : DayOfWeek.values()) {
			hours.put(day, day == DayOfWeek.SUNDAY
				? new DayHours(true, null, null)
				: new DayHours(false, LocalTime.of(10, 0), LocalTime.of(20, 0)));
		}
		when(shop.getBusinessHour()).thenReturn(hours);
		when(shopRepository.findByIdAndDeletedAtIsNull(SHOP_ID)).thenReturn(Optional.of(shop));
		when(designerRepository.findByIdAndShop_Id(DESIGNER_ID, SHOP_ID)).thenReturn(Optional.of(designer));

		response = pendingResponse(NOW.plusHours(3),
			List.of(PreferredSlot.anyTime(TODAY), PreferredSlot.anyTime(THU),
				PreferredSlot.range(SAT, LocalTime.of(12, 0), LocalTime.of(16, 0)), PreferredSlot.anyTime(SUN)));
		when(responseRepository.findShopResponseForUpdate(RESPONSE_ID, SHOP_ID)).thenReturn(Optional.of(response));
	}

	// 시간 무관은 그날 영업시간 전체로, 시간 지정은 고른 시간으로 일정을 저장하고 고객에게 알리는지 확인합니다.
	@Test
	@SuppressWarnings("unchecked")
	void proposesWithAnyAndRangeSchedules() {
		service.propose(OWNER_ID, SHOP_ID, RESPONSE_ID, proposal(90,
			new Schedule(THU, SlotTimeType.ANY, null, null, DESIGNER_ID),
			range(SAT, 13, 15)));

		assertEquals(EstimateResponseStatus.PROPOSED, response.getStatus());
		assertEquals(68000, response.getPrice());
		assertEquals(90, response.getDurationTimes());
		assertNull(response.getShopNote());
		assertEquals(NOW, response.getRespondedAt());

		ArgumentCaptor<List<EstimateSchedule>> captor = ArgumentCaptor.forClass(List.class);
		verify(scheduleRepository).saveAll(captor.capture());
		List<EstimateSchedule> saved = captor.getValue();
		assertEquals(List.of(THU.atTime(10, 0), SAT.atTime(13, 0)),
			saved.stream().map(EstimateSchedule::getStartsAt).toList());
		assertEquals(List.of(THU.atTime(20, 0), SAT.atTime(15, 0)),
			saved.stream().map(EstimateSchedule::getEndsAt).toList());
		assertEquals(List.of(SlotTimeType.ANY, SlotTimeType.RANGE),
			saved.stream().map(EstimateSchedule::getTimeType).toList());
		assertEquals(designer, saved.getFirst().getDesigner());
		assertEquals(response, saved.getFirst().getEstimateResponse());
		verify(notificationService).notify(eq(CUSTOMER_ID), eq(NotificationType.ESTIMATE_PROPOSED), anyString(),
			anyString(), eq(ESTIMATE_ID));
	}

	// 자정까지 영업하는 날의 시간 무관 일정은 다음 날 00:00에 끝나는지 확인합니다.
	@Test
	@SuppressWarnings("unchecked")
	void anyTimeUntilMidnightEndsAtNextDayStart() {
		when(shop.getBusinessHour()).thenReturn(
			Map.of(DayOfWeek.THURSDAY, new DayHours(false, LocalTime.of(18, 0), LocalTime.of(2, 0))));

		service.propose(OWNER_ID, SHOP_ID, RESPONSE_ID,
			proposal(60, new Schedule(THU, SlotTimeType.ANY, null, null, DESIGNER_ID)));

		ArgumentCaptor<List<EstimateSchedule>> captor = ArgumentCaptor.forClass(List.class);
		verify(scheduleRepository).saveAll(captor.capture());
		assertEquals(THU.atTime(18, 0), captor.getValue().getFirst().getStartsAt());
		assertEquals(THU.plusDays(1).atStartOfDay(), captor.getValue().getFirst().getEndsAt());
	}

	// 고객 희망 날짜가 아니면 보낼 수 없는지 확인합니다.
	@Test
	void rejectsDateTheCustomerDidNotRequest() {
		assertProposalFails(EstimateErrorCode.PROPOSAL_DATE_NOT_REQUESTED, proposal(90, range(THU.plusDays(1), 13, 15)));
	}

	// 희망 날짜여도 오늘이면 보낼 수 없는지 확인합니다 (당일 예약은 전화로만).
	@Test
	void rejectsToday() {
		assertProposalFails(EstimateErrorCode.PROPOSAL_DATE_PASSED, proposal(90, range(TODAY, 17, 19)));
	}

	// 같은 날짜에 떨어지거나 맞닿은 시간대를 여러 개 보낼 수 있는지 확인합니다.
	@Test
	@SuppressWarnings("unchecked")
	void proposesSeveralRangesOnTheSameDate() {
		service.propose(OWNER_ID, SHOP_ID, RESPONSE_ID,
			proposal(60, range(THU, 14, 16), range(THU, 10, 11), range(THU, 16, 17)));

		ArgumentCaptor<List<EstimateSchedule>> captor = ArgumentCaptor.forClass(List.class);
		verify(scheduleRepository).saveAll(captor.capture());
		assertEquals(List.of(THU.atTime(14, 0), THU.atTime(10, 0), THU.atTime(16, 0)),
			captor.getValue().stream().map(EstimateSchedule::getStartsAt).toList());
		assertEquals(EstimateResponseStatus.PROPOSED, response.getStatus());
	}

	// 같은 날짜에 시간대가 겹치거나 시간 무관과 다른 일정을 함께 보낼 수 없는지 확인합니다.
	@Test
	void rejectsOverlappingSchedulesOnTheSameDate() {
		Schedule any = new Schedule(THU, SlotTimeType.ANY, null, null, DESIGNER_ID);

		assertProposalFails(EstimateErrorCode.OVERLAPPING_SLOT, proposal(60, range(THU, 10, 13), range(THU, 12, 14)));
		assertProposalFails(EstimateErrorCode.OVERLAPPING_SLOT, proposal(60, range(THU, 12, 14), range(THU, 10, 13)));
		assertProposalFails(EstimateErrorCode.OVERLAPPING_SLOT, proposal(60, any, range(THU, 14, 16)));
		assertProposalFails(EstimateErrorCode.OVERLAPPING_SLOT, proposal(60, range(THU, 14, 16), any));
		assertProposalFails(EstimateErrorCode.OVERLAPPING_SLOT, proposal(60, any, any));
	}

	// 휴무일이거나 영업시간 밖의 시간이면 보낼 수 없는지 확인합니다.
	@Test
	void rejectsClosedDayAndOutsideHours() {
		assertProposalFails(EstimateErrorCode.OUTSIDE_BUSINESS_HOURS,
			proposal(90, new Schedule(SUN, SlotTimeType.ANY, null, null, DESIGNER_ID)));
		assertProposalFails(EstimateErrorCode.OUTSIDE_BUSINESS_HOURS, proposal(90, range(THU, 9, 11)));
		assertProposalFails(EstimateErrorCode.OUTSIDE_BUSINESS_HOURS, proposal(90, range(THU, 19, 21)));
	}

	// 시간 지정은 1시간 단위만 고를 수 있는지 확인합니다.
	@Test
	void rejectsRangeOffTheHour() {
		assertProposalFails(EstimateErrorCode.INVALID_SLOT_TIME, proposal(90,
			new Schedule(THU, SlotTimeType.RANGE, LocalTime.of(13, 30), LocalTime.of(15, 0), DESIGNER_ID)));
	}

	// 예약 가능 시간이 예상 소요 시간보다 짧으면 보낼 수 없는지 확인합니다.
	@Test
	void rejectsScheduleShorterThanDuration() {
		assertProposalFails(EstimateErrorCode.SCHEDULE_TOO_SHORT, proposal(90, range(THU, 13, 14)));
	}

	// 시간 무관 일정이 소요 시간보다 길어도, 예약이 받아주는 30분 단위 시작 시각이 하나도 없으면 보낼 수 없는지 확인합니다.
	// 영업 10:10~11:20(70분)에 60분 시술: 첫 시작 10:30은 11:30에 끝나 예약할 수 없다.
	@Test
	void rejectsAnyScheduleWithNoHalfHourStartThatFits() {
		givenThursdayHours(LocalTime.of(10, 10), LocalTime.of(11, 20));

		assertProposalFails(EstimateErrorCode.SCHEDULE_TOO_SHORT,
			proposal(60, new Schedule(THU, SlotTimeType.ANY, null, null, DESIGNER_ID)));
	}

	// 같은 시간 무관 일정이라도 10:30에 시작해 끝낼 수 있으면(영업 10:10~11:30) 보낼 수 있는지 확인합니다.
	@Test
	void acceptsAnyScheduleWhenOneHalfHourStartFits() {
		givenThursdayHours(LocalTime.of(10, 10), LocalTime.of(11, 30));

		service.propose(OWNER_ID, SHOP_ID, RESPONSE_ID,
			proposal(60, new Schedule(THU, SlotTimeType.ANY, null, null, DESIGNER_ID)));

		assertEquals(EstimateResponseStatus.PROPOSED, response.getStatus());
	}

	// 다른 샵의 디자이너면 보낼 수 없는지 확인합니다.
	@Test
	void rejectsDesignerOfAnotherShop() {
		when(designerRepository.findByIdAndShop_Id(anyLong(), eq(SHOP_ID))).thenReturn(Optional.empty());

		assertProposalFails(EstimateErrorCode.DESIGNER_NOT_FOUND, proposal(90, range(THU, 13, 15)));
	}

	// 만료됐거나 이미 답변한 요청에는 견적서를 보낼 수 없는지 확인합니다.
	@Test
	void rejectsUnanswerableRequests() {
		ReflectionTestUtils.setField(response, "expiresAt", NOW);
		assertProposalFails(EstimateErrorCode.NOT_ANSWERABLE, proposal(90, range(THU, 13, 15)));

		ReflectionTestUtils.setField(response, "expiresAt", NOW.plusHours(3));
		ReflectionTestUtils.setField(response, "status", EstimateResponseStatus.DECLINED);
		CustomException exception = assertThrows(CustomException.class,
			() -> service.propose(OWNER_ID, SHOP_ID, RESPONSE_ID, proposal(90, range(THU, 13, 15))));
		assertEquals(EstimateErrorCode.NOT_ANSWERABLE, exception.getErrorCode());
	}

	// 이 샵의 견적 응답이 아니면 찾을 수 없다는 오류를 내는지 확인합니다.
	@Test
	void rejectsResponseOfAnotherShop() {
		when(responseRepository.findShopResponseForUpdate(anyLong(), eq(SHOP_ID))).thenReturn(Optional.empty());

		CustomException exception = assertThrows(CustomException.class,
			() -> service.propose(OWNER_ID, SHOP_ID, 77L, proposal(90, range(THU, 13, 15))));

		assertEquals(EstimateErrorCode.NOT_FOUND, exception.getErrorCode());
	}

	// 다른 사람의 샵이면 견적 요청을 조회하지 않고 권한 오류를 내는지 확인합니다.
	@Test
	void rejectsNonOwner() {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.propose(99L, SHOP_ID, RESPONSE_ID, proposal(90, range(THU, 13, 15))));
		assertEquals(ShopErrorCode.NOT_OWNER, exception.getErrorCode());

		exception = assertThrows(CustomException.class, () -> service.decline(99L, SHOP_ID, RESPONSE_ID, "사유"));
		assertEquals(ShopErrorCode.NOT_OWNER, exception.getErrorCode());
		verifyNoInteractions(responseRepository, notificationService);
	}

	// 시술 불가로 거절하면 앞뒤 공백을 뺀 사유를 저장하고 고객에게 알리는지 확인합니다.
	@Test
	void declinesWithReason() {
		service.decline(OWNER_ID, SHOP_ID, RESPONSE_ID, "  디자인 시술이 어려워요 ");

		assertEquals(EstimateResponseStatus.DECLINED, response.getStatus());
		assertEquals("디자인 시술이 어려워요", response.getDeclineReason());
		assertEquals(NOW, response.getRespondedAt());
		verify(notificationService).notify(eq(CUSTOMER_ID), eq(NotificationType.ESTIMATE_DECLINED), anyString(),
			anyString(), eq(ESTIMATE_ID));
	}

	// 만료된 요청은 시술 불가로 거절할 수 없는지 확인합니다.
	@Test
	void rejectsDecliningExpiredRequest() {
		ReflectionTestUtils.setField(response, "expiresAt", NOW.minusMinutes(1));

		CustomException exception = assertThrows(CustomException.class,
			() -> service.decline(OWNER_ID, SHOP_ID, RESPONSE_ID, "사유"));

		assertEquals(EstimateErrorCode.NOT_ANSWERABLE, exception.getErrorCode());
		assertEquals(EstimateResponseStatus.PENDING, response.getStatus());
		verifyNoInteractions(notificationService);
	}

	/** 실패하면 응답 상태가 그대로이고, 일정 저장과 알림이 없어야 한다. */
	private void assertProposalFails(EstimateErrorCode expected, EstimateProposalRequest request) {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.propose(OWNER_ID, SHOP_ID, RESPONSE_ID, request));

		assertEquals(expected, exception.getErrorCode());
		assertEquals(EstimateResponseStatus.PENDING, response.getStatus());
		verify(scheduleRepository, never()).saveAll(any());
		verifyNoInteractions(notificationService);
	}

	/** 목요일만 주어진 영업시간으로 바꾸고 나머지 요일은 그대로 둔다. */
	private void givenThursdayHours(LocalTime opensAt, LocalTime closesAt) {
		Map<DayOfWeek, DayHours> hours = new EnumMap<>(shop.getBusinessHour());
		hours.put(DayOfWeek.THURSDAY, new DayHours(false, opensAt, closesAt));
		when(shop.getBusinessHour()).thenReturn(hours);
	}

	private static EstimateProposalRequest proposal(int durationMinutes, Schedule... schedules) {
		return new EstimateProposalRequest(68000, durationMinutes, List.of(schedules));
	}

	private static Schedule range(LocalDate date, int startHour, int endHour) {
		return new Schedule(date, SlotTimeType.RANGE, LocalTime.of(startHour, 0), LocalTime.of(endHour, 0),
			DESIGNER_ID);
	}

	private EstimateResponse pendingResponse(LocalDateTime expiresAt, List<PreferredSlot> slots) {
		User customer = mock(User.class);
		when(customer.getId()).thenReturn(CUSTOMER_ID);
		Estimate estimate = Estimate.builder().user(customer).estimateImageUrl("estimates/x.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(slots).expiresAt(expiresAt)
			.removalType(RemovalType.NONE).build();
		ReflectionTestUtils.setField(estimate, "id", ESTIMATE_ID);
		EstimateResponse pending = EstimateResponse.builder().estimate(estimate).shop(shop)
			.status(EstimateResponseStatus.PENDING).expiresAt(expiresAt).build();
		ReflectionTestUtils.setField(pending, "id", RESPONSE_ID);
		return pending;
	}
}
