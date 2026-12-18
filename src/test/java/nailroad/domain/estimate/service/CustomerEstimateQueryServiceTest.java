package nailroad.domain.estimate.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import nailroad.domain.estimate.code.EstimateErrorCode;
import nailroad.domain.estimate.dto.CustomerEstimateDetailResponse;
import nailroad.domain.estimate.dto.CustomerEstimateDetailResponse.Schedule;
import nailroad.domain.estimate.dto.CustomerEstimateDetailResponse.ShopAnswer;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.enums.SlotTimeType;
import nailroad.domain.estimate.repository.EstimateRepository;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.estimate.repository.EstimateScheduleRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

class CustomerEstimateQueryServiceTest {

	private static final long CUSTOMER_ID = 7L;
	private static final long ESTIMATE_ID = 100L;
	/** 2026-12-01 (화) 15:00 */
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 0);
	private static final LocalDate THU = NOW.toLocalDate().plusDays(2);

	private final EstimateRepository estimateRepository = mock(EstimateRepository.class);
	private final EstimateResponseRepository responseRepository = mock(EstimateResponseRepository.class);
	private final EstimateScheduleRepository scheduleRepository = mock(EstimateScheduleRepository.class);
	private final Clock clock = Clock.fixed(NOW.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
	private final CustomerEstimateQueryService service = new CustomerEstimateQueryService(estimateRepository,
		responseRepository, scheduleRepository, new CloudFrontImageUrlService("https://cdn.example.com"), clock);

	private Estimate estimate;

	@BeforeEach
	void setUp() {
		User customer = User.builder().authProvider(AuthProvider.KAKAO).providerUserId("customer").build();
		ReflectionTestUtils.setField(customer, "id", CUSTOMER_ID);
		estimate = Estimate.builder().user(customer).estimateImageUrl("estimates/7/a.jpg")
			.requestType(EstimateRequestType.REGION)
			.preferredSlots(List.of(PreferredSlot.anyTime(THU.plusDays(1)), PreferredSlot.anyTime(THU)))
			.expiresAt(NOW.plusHours(20)).extensionRequired(false).removalType(RemovalType.NONE).build();
		ReflectionTestUtils.setField(estimate, "id", ESTIMATE_ID);
		when(estimateRepository.findById(ESTIMATE_ID)).thenReturn(Optional.of(estimate));
	}

	// 견적서를 보낸 샵은 예약 신청에 쓸 일정 ID·시작 가능 시각을, 시술 불가 샵은 사유를, 대기 중인 샵은 상태만 주는지 확인합니다.
	@Test
	void returnsScheduleIdsStartTimesAndDeclineReasonPerShop() {
		EstimateResponse proposed = response(11L, shop(21L, "네일로드"));
		proposed.propose(68000, 90, null, NOW.minusHours(1));
		EstimateResponse declined = response(12L, shop(22L, "손끝"));
		declined.decline("해당 디자인은 어려워요", NOW.minusHours(2));
		EstimateResponse pending = response(13L, shop(23L, "다른샵"));
		when(responseRepository.findAllWithShopByEstimateId(ESTIMATE_ID))
			.thenReturn(List.of(proposed, declined, pending));
		EstimateSchedule schedule = schedule(501L, proposed, THU.atTime(12, 0), THU.atTime(15, 0));
		when(scheduleRepository.findAllWithDesignerByResponseIds(List.of(11L))).thenReturn(List.of(schedule));

		CustomerEstimateDetailResponse detail = service.getMyEstimate(CUSTOMER_ID, ESTIMATE_ID);

		assertEquals(ESTIMATE_ID, detail.estimateId());
		assertEquals("https://cdn.example.com/estimates/7/a.jpg", detail.imageUrl());
		assertEquals(List.of(THU, THU.plusDays(1)), detail.preferredSlots().stream().map(PreferredSlot::date).toList());
		assertEquals(List.of(11L, 12L, 13L), detail.answers().stream().map(ShopAnswer::estimateResponseId).toList());

		ShopAnswer proposedAnswer = detail.answers().get(0);
		assertEquals(EstimateResponseStatus.PROPOSED, proposedAnswer.status());
		assertEquals("네일로드", proposedAnswer.shopName());
		assertEquals("https://cdn.example.com/shops/21/a.jpg", proposedAnswer.shopImageUrl());
		assertEquals(68000, proposedAnswer.proposal().price());
		Schedule sent = proposedAnswer.proposal().schedules().getFirst();
		assertEquals(501L, sent.estimateScheduleId());
		assertEquals(THU, sent.date());
		assertEquals("서연", sent.designerName());
		assertEquals(List.of(LocalTime.of(12, 0), LocalTime.of(12, 30), LocalTime.of(13, 0), LocalTime.of(13, 30)),
			sent.startTimes());

		ShopAnswer declinedAnswer = detail.answers().get(1);
		assertEquals(EstimateResponseStatus.DECLINED, declinedAnswer.status());
		assertEquals("해당 디자인은 어려워요", declinedAnswer.declineReason());
		assertNull(declinedAnswer.proposal());

		ShopAnswer pendingAnswer = detail.answers().get(2);
		assertEquals(EstimateResponseStatus.PENDING, pendingAnswer.status());
		assertNull(pendingAnswer.proposal());
		assertNull(pendingAnswer.declineReason());
	}

	// 첫 희망 날짜 당일 오전에 조회하면(견적서는 아직 유효), 당일 일정은 시작 시각을 비우고 다음 날 일정만 주는지 확인합니다.
	// 당일 예약은 예약 신청에서 SAME_DAY_NOT_ALLOWED로 거절되기 때문이다. 일정 자체는 이력으로 남긴다.
	@Test
	void emptiesStartTimesForTodaysScheduleWhileTheProposalIsStillValid() {
		EstimateSchedule today = givenProposalWithSchedulesOnThuAndFri();

		Schedule[] schedules = schedulesSeenAt(THU.atTime(9, 0));

		assertEquals(EstimateResponseStatus.PROPOSED, statusSeenAt(THU.atTime(9, 0)));
		assertEquals(today.getId(), schedules[0].estimateScheduleId());
		assertEquals(List.of(), schedules[0].startTimes());
		assertEquals(List.of(LocalTime.of(12, 0), LocalTime.of(12, 30), LocalTime.of(13, 0), LocalTime.of(13, 30)),
			schedules[1].startTimes());
	}

	// 견적서가 만료되면(답변 후 24시간) 모든 일정의 시작 시각을 비우는지 확인합니다.
	@Test
	void emptiesAllStartTimesOnceTheProposalExpires() {
		givenProposalWithSchedulesOnThuAndFri();

		Schedule[] schedules = schedulesSeenAt(THU.atTime(16, 0));

		assertEquals(EstimateResponseStatus.EXPIRED, statusSeenAt(THU.atTime(16, 0)));
		assertEquals(List.of(), schedules[0].startTimes());
		assertEquals(List.of(), schedules[1].startTimes());
	}

	/** 수요일 15:00에 견적서를 보낸다(목요일 15:00까지 유효). 일정은 목·금 12:00~15:00, 90분. */
	private EstimateSchedule givenProposalWithSchedulesOnThuAndFri() {
		EstimateResponse proposed = response(11L, shop(21L, "네일로드"));
		proposed.propose(68000, 90, null, THU.minusDays(1).atTime(15, 0));
		when(responseRepository.findAllWithShopByEstimateId(ESTIMATE_ID)).thenReturn(List.of(proposed));
		EstimateSchedule thu = schedule(501L, proposed, THU.atTime(12, 0), THU.atTime(15, 0));
		EstimateSchedule fri = schedule(502L, proposed, THU.plusDays(1).atTime(12, 0), THU.plusDays(1).atTime(15, 0));
		when(scheduleRepository.findAllWithDesignerByResponseIds(List.of(11L))).thenReturn(List.of(thu, fri));
		return thu;
	}

	private Schedule[] schedulesSeenAt(LocalDateTime at) {
		return serviceAt(at).getMyEstimate(CUSTOMER_ID, ESTIMATE_ID).answers().getFirst().proposal().schedules()
			.toArray(Schedule[]::new);
	}

	private EstimateResponseStatus statusSeenAt(LocalDateTime at) {
		return serviceAt(at).getMyEstimate(CUSTOMER_ID, ESTIMATE_ID).answers().getFirst().status();
	}

	private CustomerEstimateQueryService serviceAt(LocalDateTime at) {
		Clock fixed = Clock.fixed(at.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
		return new CustomerEstimateQueryService(estimateRepository, responseRepository, scheduleRepository,
			new CloudFrontImageUrlService("https://cdn.example.com"), fixed);
	}

	// 시작 가능 시각이 다른 시간처럼 "HH:mm" 문자열 목록으로 나가는지 확인합니다.
	@Test
	void writesStartTimesAsHourMinuteStrings() {
		Schedule schedule = new Schedule(501L, THU, SlotTimeType.ANY, LocalTime.of(12, 0), LocalTime.of(13, 30),
			5L, "서연", List.of(LocalTime.of(12, 0), LocalTime.of(12, 30)));

		String json = JsonMapper.builder().build().writeValueAsString(schedule);

		assertTrue(json.contains("\"startTimes\":[\"12:00\",\"12:30\"]"), json);
		assertTrue(json.contains("\"startTime\":\"12:00\""), json);
	}

	// 답변한 샵이 없으면 일정을 조회하지 않고 대기 상태만 주는지 확인합니다.
	@Test
	void skipsScheduleLookupWhenNoShopHasProposed() {
		when(responseRepository.findAllWithShopByEstimateId(ESTIMATE_ID))
			.thenReturn(List.of(response(13L, shop(23L, "다른샵"))));

		CustomerEstimateDetailResponse detail = service.getMyEstimate(CUSTOMER_ID, ESTIMATE_ID);

		assertEquals(1, detail.answers().size());
		verify(scheduleRepository, never()).findAllWithDesignerByResponseIds(any());
	}

	// 다른 고객의 견적이나 없는 견적은 같은 404로 답하는지 확인합니다.
	@Test
	void hidesOtherCustomersEstimates() {
		assertNotFound(8L, ESTIMATE_ID);
		when(estimateRepository.findById(999L)).thenReturn(Optional.empty());
		assertNotFound(CUSTOMER_ID, 999L);
		verify(responseRepository, never()).findAllWithShopByEstimateId(any());
	}

	private void assertNotFound(Long userId, Long estimateId) {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.getMyEstimate(userId, estimateId));
		assertEquals(EstimateErrorCode.NOT_FOUND, exception.getErrorCode());
	}

	private EstimateResponse response(long id, Shop shop) {
		EstimateResponse response = EstimateResponse.builder().estimate(estimate).shop(shop)
			.status(EstimateResponseStatus.PENDING).expiresAt(estimate.getExpiresAt()).build();
		ReflectionTestUtils.setField(response, "id", id);
		return response;
	}

	private static Shop shop(long id, String name) {
		Shop shop = Shop.builder().shopName(name).shopImage(List.of("shops/" + id + "/a.jpg")).build();
		ReflectionTestUtils.setField(shop, "id", id);
		return shop;
	}

	private static EstimateSchedule schedule(long id, EstimateResponse response, LocalDateTime startsAt,
			LocalDateTime endsAt) {
		Designer designer = Designer.builder().name("서연").build();
		ReflectionTestUtils.setField(designer, "id", 5L);
		EstimateSchedule schedule = EstimateSchedule.builder().estimateResponse(response).designer(designer)
			.startsAt(startsAt).endsAt(endsAt).timeType(SlotTimeType.RANGE).build();
		ReflectionTestUtils.setField(schedule, "id", id);
		return schedule;
	}
}
