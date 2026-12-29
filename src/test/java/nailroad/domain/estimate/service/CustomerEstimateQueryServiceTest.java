package nailroad.domain.estimate.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import nailroad.domain.estimate.code.EstimateErrorCode;
import nailroad.domain.estimate.dto.CustomerEstimateDetailResponse;
import nailroad.domain.estimate.dto.CustomerEstimateListResponse;
import nailroad.domain.estimate.dto.CustomerEstimateDetailResponse.Schedule;
import nailroad.domain.estimate.dto.CustomerEstimateDetailResponse.ShopAnswer;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.CustomerEstimateFilter;
import nailroad.domain.estimate.enums.CustomerEstimateStatus;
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
import nailroad.domain.shop.entity.Shop.ShopEvent;
import nailroad.domain.shop.enums.ShopEventDiscountType;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.SliceImpl;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

class CustomerEstimateQueryServiceTest {

	private static final long CUSTOMER_ID = 7L;
	private static final long ESTIMATE_ID = 100L;
	/** 2026-12-01 (화) 15:00 */
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 0);
	private static final LocalDate THU = NOW.toLocalDate().plusDays(2);
	private static final PreferredSlot MORNING = PreferredSlot.range(THU, LocalTime.of(10, 0), LocalTime.of(11, 0));
	private static final PreferredSlot AFTERNOON = PreferredSlot.range(THU, LocalTime.of(14, 0), LocalTime.of(16, 0));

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
			.preferredSlots(List.of(PreferredSlot.anyTime(THU.plusDays(1)), AFTERNOON, MORNING))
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
		assertEquals(List.of(MORNING, AFTERNOON, PreferredSlot.anyTime(THU.plusDays(1))), detail.preferredSlots());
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

	// 샵이 예약을 거절한 견적은 견적서가 만료되기 전이라도 거절로 내려주고, 시작 시각을 비우는지 확인합니다.
	@Test
	void emptiesAllStartTimesOnceTheShopRejectsTheReservation() {
		givenProposalWithSchedulesOnThuAndFri().getEstimateResponse().declineProposal();

		CustomerEstimateDetailResponse detail = serviceAt(THU.atTime(9, 0)).getMyEstimate(CUSTOMER_ID, ESTIMATE_ID);

		assertEquals(CustomerEstimateStatus.DECLINED, detail.status());
		ShopAnswer answer = detail.answers().getFirst();
		assertEquals(EstimateResponseStatus.DECLINED, answer.status());
		assertNull(answer.declineReason());
		answer.proposal().schedules().forEach(schedule -> assertEquals(List.of(), schedule.startTimes()));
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

	// 이름으로 첫 방문 할인을 찾아 적용한 금액을 주고, 첫 방문 할인이 아니면 null을 주는지 확인합니다.
	@ParameterizedTest
	@CsvSource(value = {
		"첫방문 할인, PERCENT, 7, 63286",
		"첫 방문 할인, AMOUNT, 5000, 63050",
		"신규 고객 10%, PERCENT, 10, 61245",
		"첫 예약 할인, AMOUNT, 70000, 0",
		"수험생 할인, PERCENT, 10, null"
	}, nullValues = "null")
	void showsFirstVisitPrice(String name, ShopEventDiscountType type, int value, Integer expected) {
		assertEquals(expected, firstVisitPriceWith(new ShopEvent(name, type, value, null)));
	}

	// 첫 방문 할인이 여러 개면 가장 저렴한 금액을 주는지 확인합니다.
	@Test
	void showsCheapestFirstVisitPrice() {
		assertEquals(61245, firstVisitPriceWith(
			new ShopEvent("첫방문 할인", ShopEventDiscountType.AMOUNT, 5000, null),
			new ShopEvent("신규 고객 할인", ShopEventDiscountType.PERCENT, 10, null),
			new ShopEvent("수험생 할인", ShopEventDiscountType.PERCENT, 50, null)));
	}

	/** 이벤트가 있는 샵이 68,050원을 제안했을 때의 첫 방문 예상가 */
	private Integer firstVisitPriceWith(ShopEvent... events) {
		Shop shop = shop(21L, "네일로드");
		ReflectionTestUtils.setField(shop, "events", List.of(events));
		EstimateResponse proposed = response(11L, shop);
		proposed.propose(68050, 90, null, NOW);
		when(responseRepository.findAllWithShopByEstimateId(ESTIMATE_ID)).thenReturn(List.of(proposed));
		return service.getMyEstimate(CUSTOMER_ID, ESTIMATE_ID).answers().getFirst().proposal().firstVisitPrice();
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

	// 목록 항목에 견적 상태, 위치·반경, 응답 수(만료된 견적서 포함), 중복 없는 희망 날짜, 이미지 URL을 담고,
	// 다음 페이지 cursor를 주는지 확인합니다.
	@Test
	void listsMyEstimatesWithStatusLocationAndDates() {
		Estimate region = estimate(101L, EstimateRequestType.REGION, "서대문구", 1.5);
		EstimateResponse proposed = EstimateResponse.builder().estimate(region).shop(shop(21L, "네일로드"))
			.status(EstimateResponseStatus.PENDING).expiresAt(NOW.plusHours(20)).build();
		proposed.propose(68000, 90, null, NOW.minusHours(1));
		EstimateResponse expiredProposal = EstimateResponse.builder().estimate(region).shop(shop(22L, "손끝"))
			.status(EstimateResponseStatus.PENDING).expiresAt(NOW.plusHours(20)).build();
		expiredProposal.propose(70000, 90, null, NOW.minusDays(2));
		EstimateResponse declined = EstimateResponse.builder().estimate(region).shop(shop(23L, "다른샵"))
			.status(EstimateResponseStatus.PENDING).expiresAt(NOW.plusHours(20)).build();
		declined.decline("어려워요", NOW.minusHours(2));
		givenPage(CustomerEstimateFilter.ALL, true, region);
		when(responseRepository.findAllWithShopByEstimateIds(List.of(101L)))
			.thenReturn(List.of(proposed, expiredProposal, declined));

		CustomerEstimateListResponse response = service.getMyEstimates(CUSTOMER_ID, null, null, null);

		CustomerEstimateListResponse.Item item = response.items().getFirst();
		assertEquals(101L, item.estimateId());
		assertEquals(CustomerEstimateStatus.ARRIVED, item.status());
		assertEquals("https://cdn.example.com/estimates/7/a.jpg", item.imageUrl());
		assertEquals("서대문구", item.location());
		assertEquals(1.5, item.radiusKm());
		assertNull(item.shopName());
		assertEquals(3, item.requestedShopCount());
		assertEquals(2, item.proposalCount());
		assertEquals(List.of(THU, THU.plusDays(1)), item.preferredDates());
		assertEquals(20, response.size());
		assertTrue(response.hasNext());
		assertEquals(101L, response.nextCursor());
	}

	// 지정샵 요청은 요청한 샵 이름을 주고, 예약이 있으면 예약 완료로 내려주는지 확인합니다.
	@Test
	void showsShopNameOfSingleRequestAndReservedStatus() {
		Estimate single = estimate(102L, EstimateRequestType.SINGLE, null, null);
		EstimateResponse response = EstimateResponse.builder().estimate(single).shop(shop(21L, "손샘물"))
			.status(EstimateResponseStatus.AUTO_CLOSED).expiresAt(NOW.plusHours(20)).build();
		givenPage(CustomerEstimateFilter.RESERVED, false, single);
		when(responseRepository.findAllWithShopByEstimateIds(List.of(102L))).thenReturn(List.of(response));
		when(estimateRepository.findReservedIds(List.of(102L))).thenReturn(Set.of(102L));

		CustomerEstimateListResponse.Item item = service.getMyEstimates(CUSTOMER_ID, CustomerEstimateFilter.RESERVED,
			null, null).items().getFirst();

		assertEquals(CustomerEstimateStatus.RESERVED, item.status());
		assertEquals("손샘물", item.shopName());
		assertNull(item.radiusKm());
	}

	// 견적이 없으면 응답을 조회하지 않고 빈 목록을 주는지 확인합니다.
	@Test
	void returnsEmptyListWithoutLoadingResponses() {
		givenPage(CustomerEstimateFilter.CLOSED, false);

		CustomerEstimateListResponse response = service.getMyEstimates(CUSTOMER_ID, CustomerEstimateFilter.CLOSED,
			null, null);

		assertEquals(List.of(), response.items());
		assertNull(response.nextCursor());
		verify(responseRepository, never()).findAllWithShopByEstimateIds(anyCollection());
	}

	// 받은 cursor보다 작은 ID부터 받은 크기만큼 조회하는지 확인합니다.
	@Test
	void pagesFromTheGivenCursor() {
		when(estimateRepository.findCustomerPage(CUSTOMER_ID, 50L, NOW, CustomerEstimateFilter.ALL,
			PageRequest.ofSize(5))).thenReturn(new SliceImpl<>(List.of(), PageRequest.ofSize(5), false));

		assertEquals(5, service.getMyEstimates(CUSTOMER_ID, null, 50L, 5).size());
	}

	// 페이지 크기가 1~100을 벗어나거나 cursor가 1보다 작으면 조회하지 않고 400을 내는지 확인합니다.
	@ParameterizedTest
	@CsvSource(value = {"null, 0", "null, 101", "0, 20", "-1, 20"}, nullValues = "null")
	void rejectsInvalidPageRequest(Long cursor, Integer size) {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.getMyEstimates(CUSTOMER_ID, null, cursor, size));

		assertEquals(GlobalErrorCode.BAD_REQUEST, exception.getErrorCode());
		verifyNoInteractions(responseRepository);
	}

	// 견적 상세에도 견적 상태와 위치·반경을 담는지 확인합니다.
	@Test
	void includesStatusAndLocationInDetail() {
		ReflectionTestUtils.setField(estimate, "selectedLocation", "홍대입구역");
		ReflectionTestUtils.setField(estimate, "radiusKm", 0.5);
		EstimateResponse declined = response(12L, shop(22L, "손끝"));
		declined.decline("해당 디자인은 어려워요", NOW.minusHours(2));
		when(responseRepository.findAllWithShopByEstimateId(ESTIMATE_ID)).thenReturn(List.of(declined));

		CustomerEstimateDetailResponse detail = service.getMyEstimate(CUSTOMER_ID, ESTIMATE_ID);

		assertEquals(CustomerEstimateStatus.DECLINED, detail.status());
		assertEquals("홍대입구역", detail.location());
		assertEquals(0.5, detail.radiusKm());
		assertNull(detail.shopName());
	}

	private void givenPage(CustomerEstimateFilter filter, boolean hasNext, Estimate... estimates) {
		when(estimateRepository.findCustomerPage(eq(CUSTOMER_ID), eq(Long.MAX_VALUE), eq(NOW), eq(filter),
			any(Pageable.class))).thenReturn(new SliceImpl<>(List.of(estimates), PageRequest.ofSize(20), hasNext));
	}

	private Estimate estimate(long id, EstimateRequestType type, String location, Double radiusKm) {
		Estimate created = Estimate.builder().user(estimate.getUser()).estimateImageUrl("estimates/7/a.jpg")
			.requestType(type)
			.preferredSlots(List.of(PreferredSlot.anyTime(THU.plusDays(1)), PreferredSlot.anyTime(THU),
				PreferredSlot.anyTime(THU.plusDays(1))))
			.expiresAt(NOW.plusHours(20)).removalType(RemovalType.NONE).selectedLocation(location)
			.radiusKm(radiusKm).build();
		ReflectionTestUtils.setField(created, "id", id);
		return created;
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

	// 목록 조회의 세 쿼리(견적·응답·예약)가 같은 시점의 데이터를 보도록 REPEATABLE_READ로 묶였는지 확인합니다.
	@Test
	void readsTheListInOneSnapshot() throws NoSuchMethodException {
		Transactional transactional = CustomerEstimateQueryService.class.getMethod("getMyEstimates", Long.class,
			CustomerEstimateFilter.class, Long.class, Integer.class).getAnnotation(Transactional.class);

		assertEquals(Isolation.REPEATABLE_READ, transactional.isolation());
		assertTrue(transactional.readOnly());
	}
}
