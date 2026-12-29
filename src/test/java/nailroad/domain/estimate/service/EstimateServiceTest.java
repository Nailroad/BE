package nailroad.domain.estimate.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.estimate.code.EstimateErrorCode;
import nailroad.domain.estimate.dto.EstimateCreateRequest;
import nailroad.domain.estimate.dto.EstimateCreateResponse;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.repository.EstimateRepository;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.service.NotificationService;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.Shop.DayHours;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.enums.ShopStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.code.BaseErrorCode;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

class EstimateServiceTest {

	private static final long CUSTOMER_ID = 7L;
	private static final long OWNER_ID = 8L;
	private static final long SHOP_ID = 3L;
	private static final long DESIGN_ID = 12L;
	/** 2026-12-01(화) 15:00 KST */
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 0);
	private static final LocalDate TOMORROW = NOW.toLocalDate().plusDays(1);
	private static final BigDecimal LAT = new BigDecimal("37.4979000");
	private static final BigDecimal LNG = new BigDecimal("127.0276000");
	private static final String UPLOADED_KEY = "estimates/7/123e4567-e89b-12d3-a456-426614174000.jpg";

	private final EstimateRepository estimateRepository = mock(EstimateRepository.class);
	private final EstimateResponseRepository estimateResponseRepository = mock(EstimateResponseRepository.class);
	private final DesignRepository designRepository = mock(DesignRepository.class);
	private final ShopRepository shopRepository = mock(ShopRepository.class);
	private final UserRepository userRepository = mock(UserRepository.class);
	private final NotificationService notificationService = mock(NotificationService.class);
	private final Clock clock = Clock.fixed(NOW.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
	private final EstimateService service = new EstimateService(estimateRepository, estimateResponseRepository,
		designRepository, shopRepository, userRepository, notificationService, clock);

	private Shop shop;
	private Design design;

	@BeforeEach
	void setUp() {
		shop = shop(ShopApprovalStatus.APPROVED, ShopStatus.OPERATING, everyDay(10, 20));
		ReflectionTestUtils.setField(shop, "id", SHOP_ID);
		design = Design.builder().shop(shop).name("glitter").designImageUrl("designs/glitter.jpg").build();
		when(userRepository.findByIdForUpdate(CUSTOMER_ID)).thenReturn(Optional.of(user(CUSTOMER_ID)));
		when(userRepository.findByIdForUpdate(OWNER_ID)).thenReturn(Optional.of(user(OWNER_ID)));
		when(shopRepository.findEstimateShop(SHOP_ID)).thenReturn(Optional.of(shop));
		when(designRepository.findByIdAndVisibleTrueAndDeletedAtIsNull(DESIGN_ID)).thenReturn(Optional.of(design));
		when(estimateRepository.save(any(Estimate.class))).thenAnswer(invocation -> {
			Estimate saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 100L);
			return saved;
		});
	}

	// 디자인에서 지정샵에 요청하면 디자인 이미지로 견적을 저장하고 그 샵에 대기 응답을 만드는지 확인합니다.
	@Test
	void createsSingleShopEstimateFromDesign() {
		EstimateCreateResponse response = service.create(CUSTOMER_ID, request(DESIGN_ID, null,
			List.of(PreferredSlot.anyTime(TOMORROW))));

		Estimate estimate = savedEstimate();
		assertSame(design, estimate.getDesign());
		assertEquals("designs/glitter.jpg", estimate.getEstimateImageUrl());
		assertEquals(EstimateRequestType.SINGLE, estimate.getRequestType());
		assertEquals(CUSTOMER_ID, estimate.getUser().getId());
		assertEquals("손톱이 짧아요", estimate.getCustomerRequest());
		assertNull(estimate.getExtensionCount());
		assertEquals(List.of(RemovalItem.GEL, RemovalItem.EXTENSION), estimate.getRemovalItems());

		List<EstimateResponse> responses = savedResponses();
		assertEquals(1, responses.size());
		assertSame(shop, responses.getFirst().getShop());
		assertEquals(EstimateResponseStatus.PENDING, responses.getFirst().getStatus());
		assertEquals(estimate.getExpiresAt(), responses.getFirst().getExpiresAt());

		assertEquals(new EstimateCreateResponse(100L, estimate.getExpiresAt(), 1), response);
		verify(shopRepository).findEstimateShop(SHOP_ID);
		verify(shopRepository, never()).findById(any());
	}

	// 직접 업로드한 이미지로 요청하면 디자인 없이 업로드 키를 저장하는지 확인합니다.
	@Test
	void createsEstimateFromOwnUploadedImage() {
		service.create(CUSTOMER_ID, request(null, UPLOADED_KEY, List.of(PreferredSlot.anyTime(TOMORROW))));

		Estimate estimate = savedEstimate();
		assertNull(estimate.getDesign());
		assertEquals(UPLOADED_KEY, estimate.getEstimateImageUrl());
	}

	// 디자인과 업로드 이미지를 둘 다 보내거나 둘 다 안 보내면 거절하는지 확인합니다.
	@Test
	void requiresExactlyOneImageSource() {
		List<PreferredSlot> slots = List.of(PreferredSlot.anyTime(TOMORROW));

		assertError(EstimateErrorCode.IMAGE_SOURCE_INVALID, request(DESIGN_ID, UPLOADED_KEY, slots));
		assertError(EstimateErrorCode.IMAGE_SOURCE_INVALID, request(null, null, slots));
		assertError(EstimateErrorCode.IMAGE_SOURCE_INVALID, request(null, " ", slots));
	}

	// 다른 회원 경로의 키나 다른 용도의 키, 형식이 다른 키는 거절하는지 확인합니다.
	@Test
	void rejectsUploadedKeysOutsideTheCustomersPath() {
		List<PreferredSlot> slots = List.of(PreferredSlot.anyTime(TOMORROW));

		assertError(EstimateErrorCode.INVALID_IMAGE_KEY,
			request(null, "estimates/8/123e4567-e89b-12d3-a456-426614174000.jpg", slots));
		assertError(EstimateErrorCode.INVALID_IMAGE_KEY, request(null, "designs/glitter.jpg", slots));
		assertError(EstimateErrorCode.INVALID_IMAGE_KEY, request(null, "estimates/7/../8/a.jpg", slots));
	}

	// 없는 디자인이면 거절하는지 확인합니다.
	@Test
	void rejectsMissingDesign() {
		when(designRepository.findByIdAndVisibleTrueAndDeletedAtIsNull(DESIGN_ID)).thenReturn(Optional.empty());

		assertError(DesignErrorCode.DESIGN_NOT_FOUND, request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW))));
	}

	// 디자인 견적은 디자인을 올린 샵이 아닌 다른 샵에 보내면 거절하고, 아무것도 저장하지 않는지 확인합니다.
	@Test
	void rejectsDesignEstimateToAnotherShop() {
		long otherShopId = 4L;
		Shop other = regionShop(otherShopId, everyDay(10, 20));
		when(shopRepository.findEstimateShop(otherShopId)).thenReturn(Optional.of(other));
		EstimateCreateRequest toOtherShop = new EstimateCreateRequest(DESIGN_ID, null, EstimateRequestType.SINGLE,
			otherShopId, null, null, null, null, null, List.of(PreferredSlot.anyTime(TOMORROW)), false, null, RemovalType.NONE, null,
			null);

		assertError(EstimateErrorCode.DESIGN_SHOP_ONLY, toOtherShop);
		verify(estimateRepository, never()).save(any());
	}

	// 디자인 견적은 여러 샵(REGION)으로 보낼 수 없고, 후보 샵도 조회하지 않는지 확인합니다.
	@Test
	void rejectsDesignEstimateToRegion() {
		EstimateCreateRequest designToRegion = new EstimateCreateRequest(DESIGN_ID, null, EstimateRequestType.REGION,
			null, List.of(SHOP_ID), LAT, LNG, "강남역", 1.5, List.of(PreferredSlot.anyTime(TOMORROW)), false, null,
			RemovalType.NONE, null, null);

		assertError(EstimateErrorCode.DESIGN_SHOP_ONLY, designToRegion);
		verify(shopRepository, never()).findEstimateCandidatesInRadius(any(), any(), any(), anyDouble());
		verify(estimateRepository, never()).save(any());
	}

	// 직접 업로드(매칭) 요청은 디자인과 상관없이 어느 샵에든 지정샵으로 보낼 수 있는지 확인합니다.
	@Test
	void allowsUploadedImageEstimateToAnyShop() {
		long otherShopId = 4L;
		Shop other = regionShop(otherShopId, everyDay(10, 20));
		when(shopRepository.findEstimateShop(otherShopId)).thenReturn(Optional.of(other));

		service.create(CUSTOMER_ID, new EstimateCreateRequest(null, UPLOADED_KEY, EstimateRequestType.SINGLE,
			otherShopId, null, null, null, null, null, List.of(PreferredSlot.anyTime(TOMORROW)), false, null,
			RemovalType.NONE, null, null));

		assertSame(other, savedResponses().getFirst().getShop());
	}

	// 당일이나 지난 날짜는 전화 예약 안내 에러로 거절하는지 확인합니다.
	@Test
	void rejectsTodayAndPastDates() {
		assertError(EstimateErrorCode.SAME_DAY_NOT_ALLOWED,
			request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(NOW.toLocalDate()))));
		assertError(EstimateErrorCode.SAME_DAY_NOT_ALLOWED,
			request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW), PreferredSlot.anyTime(NOW.toLocalDate().minusDays(1)))));
	}

	// 날짜를 여러 개 고를 수 있는지 확인합니다.
	@Test
	void acceptsSeveralDates() {
		service.create(CUSTOMER_ID, request(DESIGN_ID, null,
			List.of(PreferredSlot.anyTime(TOMORROW), range(TOMORROW.plusDays(1), 13, 17))));

		assertEquals(2, savedEstimate().getPreferredSlots().size());
	}

	@Test
	void acceptsDateFourteenDaysAhead() {
		service.create(CUSTOMER_ID, request(DESIGN_ID, null,
			List.of(PreferredSlot.anyTime(NOW.toLocalDate().plusDays(14)))));

		assertEquals(NOW.toLocalDate().plusDays(14), savedEstimate().getPreferredSlots().getFirst().date());
	}

	@Test
	void rejectsDateMoreThanFourteenDaysAhead() {
		assertError(EstimateErrorCode.SLOT_DATE_TOO_FAR,
			request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(NOW.toLocalDate().plusDays(15)))));
	}

	// 한 날짜에 떨어진 시간대나 맞닿은 시간대를 여러 개 고를 수 있는지 확인합니다.
	@Test
	void acceptsSeveralRangesOnOneDate() {
		List<PreferredSlot> slots = List.of(range(TOMORROW, 14, 16), range(TOMORROW, 10, 11), range(TOMORROW, 11, 12));

		service.create(CUSTOMER_ID, request(DESIGN_ID, null, slots));

		assertEquals(slots, savedEstimate().getPreferredSlots());
	}

	// 같은 날짜의 시간대가 겹치거나, 시간 무관과 다른 일정을 함께 고르면 거절하는지 확인합니다.
	@Test
	void rejectsOverlappingSlotsOnOneDate() {
		PreferredSlot any = PreferredSlot.anyTime(TOMORROW);

		assertError(EstimateErrorCode.OVERLAPPING_SLOT,
			request(DESIGN_ID, null, List.of(range(TOMORROW, 13, 15), range(TOMORROW, 10, 11), range(TOMORROW, 14, 16))));
		assertError(EstimateErrorCode.OVERLAPPING_SLOT, request(DESIGN_ID, null, List.of(any, range(TOMORROW, 13, 17))));
		assertError(EstimateErrorCode.OVERLAPPING_SLOT, request(DESIGN_ID, null, List.of(range(TOMORROW, 13, 17), any)));
		assertError(EstimateErrorCode.OVERLAPPING_SLOT, request(DESIGN_ID, null, List.of(any, any)));
	}

	// 시간 지정은 1시간 단위만 받는지 확인합니다.
	@Test
	void requiresWholeHourRanges() {
		PreferredSlot halfHour = PreferredSlot.range(TOMORROW, LocalTime.of(13, 30), LocalTime.of(15, 0));

		assertError(EstimateErrorCode.INVALID_SLOT_TIME, request(DESIGN_ID, null, List.of(halfHour)));
	}

	// 견적 요청을 받을 수 없는 샵이면 거절하는지 확인합니다.
	@Test
	void rejectsShopsThatCannotReceiveEstimates() {
		when(shopRepository.findEstimateShop(SHOP_ID)).thenReturn(Optional.empty());

		assertError(EstimateErrorCode.SHOP_NOT_AVAILABLE,
			request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW))));
	}

	// 샵 주인이 자기 샵에 견적을 요청하면 거절하는지 확인합니다.
	@Test
	void rejectsRequestToOwnShop() {
		assertError(EstimateErrorCode.OWN_SHOP, OWNER_ID,
			request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW))));
	}

	// 지정샵은 일정 하나라도 영업시간 밖이거나 휴무일이면 거절하는지 확인합니다.
	@Test
	void rejectsAnySlotOutsideBusinessHours() {
		assertError(EstimateErrorCode.OUTSIDE_BUSINESS_HOURS,
			request(DESIGN_ID, null, List.of(range(TOMORROW, 13, 15), range(TOMORROW.plusDays(1), 19, 21))));

		Map<DayOfWeek, DayHours> closedOnTomorrow = everyDay(10, 20);
		closedOnTomorrow.put(TOMORROW.getDayOfWeek(), new DayHours(true, null, null));
		when(shopRepository.findEstimateShop(SHOP_ID))
			.thenReturn(Optional.of(shop(ShopApprovalStatus.APPROVED, ShopStatus.OPERATING, closedOnTomorrow)));
		assertError(EstimateErrorCode.OUTSIDE_BUSINESS_HOURS,
			request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW))));
	}

	// 지정샵 요청에 샵을 고르지 않으면 거절하는지 확인합니다.
	@Test
	void requiresShopForSingleRequest() {
		EstimateCreateRequest withoutShop = new EstimateCreateRequest(DESIGN_ID, null, EstimateRequestType.SINGLE,
			null, null, null, null, null, null, List.of(PreferredSlot.anyTime(TOMORROW)), false, null, RemovalType.NONE, null, null);

		assertError(EstimateErrorCode.TARGET_REQUIRED, withoutShop);
	}

	// 고객이 고른 샵에만 고른 순서대로(중복 제외) 보내고, 선택 위치·반경을 저장하며, 발송한 샵 수를 돌려주는지 확인합니다.
	@Test
	void sendsRegionEstimateToTheShopsTheCustomerSelected() {
		Shop a = regionShop(21L, everyDay(10, 20));
		Shop b = regionShop(22L, everyDay(10, 20));
		Shop notSelected = regionShop(23L, everyDay(10, 20));
		givenCandidates(a, b, notSelected);

		EstimateCreateResponse response = service.create(CUSTOMER_ID,
			regionRequest(List.of(22L, 21L, 22L), LAT, LNG, 1.5, List.of(PreferredSlot.anyTime(TOMORROW))));

		Estimate estimate = savedEstimate();
		assertEquals(EstimateRequestType.REGION, estimate.getRequestType());
		assertEquals(LAT, estimate.getLatitude());
		assertEquals(LNG, estimate.getLongitude());
		assertEquals("강남역", estimate.getSelectedLocation());
		assertEquals(1.5, estimate.getRadiusKm());
		List<EstimateResponse> responses = savedResponses();
		assertEquals(List.of(b, a), responses.stream().map(EstimateResponse::getShop).toList());
		responses.forEach(saved -> assertEquals(estimate.getExpiresAt(), saved.getExpiresAt()));
		assertEquals(2, response.requestedShopCount());
	}

	// 지정샵 견적을 요청하면 그 샵 사장님에게 고객 이름과 견적 응답 ID를 담아 알리는지 확인합니다.
	@Test
	void notifiesTheShopOwnerOfANewRequest() {
		givenResponseIds();
		User customer = user(CUSTOMER_ID);
		ReflectionTestUtils.setField(customer, "name", "김고객");
		when(userRepository.findByIdForUpdate(CUSTOMER_ID)).thenReturn(Optional.of(customer));

		service.create(CUSTOMER_ID, request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW))));

		verify(notificationService).notify(OWNER_ID, NotificationType.ESTIMATE_REQUESTED, "새 견적 요청이 왔어요",
			"김고객", 500L);
	}

	// 여러 샵에 요청하면 고른 순서와 상관없이 사장님 ID 순서로 각자의 견적 응답 ID를 알리고, 이름이 없으면 "고객"으로 표시하는지 확인합니다.
	@Test
	void notifiesEverySelectedShopOwnerInOwnerIdOrder() {
		givenResponseIds();
		Shop a = regionShop(21L, everyDay(10, 20));
		Shop b = regionShop(22L, everyDay(10, 20));
		ReflectionTestUtils.setField(a.getUser(), "id", 31L);
		ReflectionTestUtils.setField(b.getUser(), "id", 32L);
		givenCandidates(a, b);

		service.create(CUSTOMER_ID,
			regionRequest(List.of(22L, 21L), LAT, LNG, 1.5, List.of(PreferredSlot.anyTime(TOMORROW))));

		InOrder inOrder = inOrder(notificationService);
		inOrder.verify(notificationService).notify(31L, NotificationType.ESTIMATE_REQUESTED, "새 견적 요청이 왔어요",
			"고객", 501L);
		inOrder.verify(notificationService).notify(32L, NotificationType.ESTIMATE_REQUESTED, "새 견적 요청이 왔어요",
			"고객", 500L);
		verifyNoMoreInteractions(notificationService);
	}

	// 고른 샵 중 하나라도 반경 안 후보(영업 중·공개·본인 샵 아님)가 아니면 요청 전체를 거절하는지 확인합니다.
	@Test
	void rejectsWhenASelectedShopIsNoLongerACandidate() {
		givenCandidates(regionShop(21L, everyDay(10, 20)));

		assertError(EstimateErrorCode.SELECTED_SHOP_NOT_AVAILABLE,
			regionRequest(List.of(21L, 99L), LAT, LNG, 1.5, List.of(PreferredSlot.anyTime(TOMORROW))));
		verify(estimateRepository, never()).save(any());
	}

	// 고른 샵 중 하나라도 희망 일정 어느 것과도 영업시간이 겹치지 않으면 요청 전체를 거절하는지 확인합니다.
	@Test
	void rejectsWhenASelectedShopIsClosedOnEveryPreferredSlot() {
		givenCandidates(regionShop(21L, everyDay(10, 20)), regionShop(22L, everyDay(18, 23)));

		assertError(EstimateErrorCode.SELECTED_SHOP_CLOSED,
			regionRequest(List.of(21L, 22L), LAT, LNG, 1.5, List.of(range(TOMORROW, 11, 14))));
		verify(estimateRepository, never()).save(any());
	}

	// 고른 샵 중 하나라도 이 고객의 활성 요청이 이미 2건이면 요청 전체를 거절하는지 확인합니다.
	@Test
	void rejectsWhenASelectedShopAlreadyHoldsTwoActiveRequests() {
		givenCandidates(regionShop(21L, everyDay(10, 20)), regionShop(22L, everyDay(10, 20)));
		when(estimateResponseRepository.findShopIdsAtActiveLimit(CUSTOMER_ID, List.of(21L, 22L), NOW, 2))
			.thenReturn(Set.of(22L));

		assertError(EstimateErrorCode.SHOP_ACTIVE_LIMIT_EXCEEDED,
			regionRequest(List.of(21L, 22L), LAT, LNG, 1.5, List.of(PreferredSlot.anyTime(TOMORROW))));
		verify(estimateRepository, never()).save(any());
	}

	// 여러 샵 요청에 고른 샵이 없으면 거절하는지 확인합니다.
	@Test
	void requiresSelectedShopsForRegionRequest() {
		List<PreferredSlot> slots = List.of(PreferredSlot.anyTime(TOMORROW));

		assertError(EstimateErrorCode.TARGET_REQUIRED, regionRequest(null, LAT, LNG, 1.5, slots));
		assertError(EstimateErrorCode.TARGET_REQUIRED, regionRequest(List.of(), LAT, LNG, 1.5, slots));
		verify(shopRepository, never()).findEstimateCandidatesInRadius(any(), any(), any(), anyDouble());
	}

	// 위치가 없으면 TARGET_REQUIRED, 반경이 없거나 0.5/1/1.5가 아니면 INVALID_RADIUS로 거절하는지 확인합니다.
	@Test
	void requiresLocationAndAllowedRadius() {
		List<PreferredSlot> slots = List.of(PreferredSlot.anyTime(TOMORROW));
		List<Long> selected = List.of(21L);

		assertError(EstimateErrorCode.TARGET_REQUIRED, regionRequest(selected, null, LNG, 1.5, slots));
		assertError(EstimateErrorCode.TARGET_REQUIRED, regionRequest(selected, LAT, null, 1.5, slots));
		assertError(EstimateErrorCode.INVALID_RADIUS, regionRequest(selected, LAT, LNG, null, slots));
		assertError(EstimateErrorCode.INVALID_RADIUS, regionRequest(selected, LAT, LNG, 3.0, slots));
		verify(shopRepository, never()).findEstimateCandidatesInRadius(any(), any(), any(), anyDouble());
	}

	private EstimateCreateRequest regionRequest(List<Long> shopIds, BigDecimal lat, BigDecimal lng,
			Double radiusKm, List<PreferredSlot> slots) {
		return new EstimateCreateRequest(null, UPLOADED_KEY, EstimateRequestType.REGION, null,
			shopIds, lat, lng, "강남역", radiusKm, slots, false, null, RemovalType.NONE, null, null);
	}

	private void givenCandidates(Shop... shops) {
		when(shopRepository.findEstimateCandidatesInRadius(eq(CUSTOMER_ID), any(), any(), anyDouble()))
			.thenReturn(List.of(shops));
	}

	/** 저장한 견적 응답에 500부터 순서대로 ID를 준다. */
	private void givenResponseIds() {
		when(estimateResponseRepository.saveAll(anyList())).thenAnswer(invocation -> {
			List<EstimateResponse> responses = invocation.getArgument(0);
			for (int i = 0; i < responses.size(); i++) {
				ReflectionTestUtils.setField(responses.get(i), "id", 500L + i);
			}
			return responses;
		});
	}

	private static Shop regionShop(long id, Map<DayOfWeek, DayHours> hours) {
		Shop shop = shop(ShopApprovalStatus.APPROVED, ShopStatus.OPERATING, hours);
		ReflectionTestUtils.setField(shop, "id", id);
		return shop;
	}

	@SuppressWarnings("unchecked")
	private List<EstimateResponse> savedResponses() {
		ArgumentCaptor<Iterable<EstimateResponse>> captor = ArgumentCaptor.forClass(Iterable.class);
		verify(estimateResponseRepository).saveAll(captor.capture());
		List<EstimateResponse> responses = new ArrayList<>();
		captor.getValue().forEach(responses::add);
		return responses;
	}

	private EstimateCreateRequest request(Long designId, String imageKey, List<PreferredSlot> slots) {
		return new EstimateCreateRequest(designId, imageKey, EstimateRequestType.SINGLE, SHOP_ID, null,
			null, null, null, null, slots, false, 5, RemovalType.SAME_SALON,
			List.of(RemovalItem.EXTENSION, RemovalItem.GEL, RemovalItem.GEL), " 손톱이 짧아요 ");
	}

	// 회원 잠금을 기다리는 사이 자정이 지나면, 잠금 이후 시각 기준으로 당일이 된 일정을 거절하는지 확인합니다.
	@Test
	void readsTheTimeAfterTheCustomerLockSoMidnightDuringTheWaitIsRespected() {
		ZoneId seoul = ZoneId.of("Asia/Seoul");
		LocalDateTime beforeMidnight = NOW.toLocalDate().atTime(23, 59, 59);
		Instant[] current = {beforeMidnight.atZone(seoul).toInstant()};
		Clock ticking = mock(Clock.class);
		when(ticking.getZone()).thenReturn(seoul);
		when(ticking.instant()).thenAnswer(invocation -> current[0]);
		when(userRepository.findByIdForUpdate(CUSTOMER_ID)).thenAnswer(invocation -> {
			current[0] = beforeMidnight.plusSeconds(2).atZone(seoul).toInstant();
			return Optional.of(user(CUSTOMER_ID));
		});
		EstimateService waitingService = new EstimateService(estimateRepository, estimateResponseRepository,
			designRepository, shopRepository, userRepository, notificationService, ticking);

		CustomException exception = assertThrows(CustomException.class, () -> waitingService.create(CUSTOMER_ID,
			request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW)))));

		assertEquals(EstimateErrorCode.SAME_DAY_NOT_ALLOWED, exception.getErrorCode());
		verify(estimateRepository, never()).save(any());
	}

	// 요청 유효기간은 24시간이지만, 마지막 희망 날짜 00:00을 넘지 않는지 확인합니다.
	@Test
	void expiresInTwentyFourHoursButNotAfterTheLastPreferredDateStarts() {
		LocalDate nextWeek = TOMORROW.plusDays(6);

		service.create(CUSTOMER_ID, request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(nextWeek))));
		service.create(CUSTOMER_ID, request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW))));
		service.create(CUSTOMER_ID, request(DESIGN_ID, null,
			List.of(PreferredSlot.anyTime(TOMORROW), PreferredSlot.anyTime(nextWeek))));

		ArgumentCaptor<Estimate> captor = ArgumentCaptor.forClass(Estimate.class);
		verify(estimateRepository, times(3)).save(captor.capture());
		assertEquals(NOW.plusHours(24), captor.getAllValues().get(0).getExpiresAt());
		assertEquals(TOMORROW.atStartOfDay(), captor.getAllValues().get(1).getExpiresAt());
		assertEquals(NOW.plusHours(24), captor.getAllValues().get(2).getExpiresAt());
	}

	// 오늘(한국 시간 00:00 이후) 이미 5건 요청했으면 거절하고, 4건이면 받는지 확인합니다.
	@Test
	void limitsNewRequestsToFivePerDay() {
		LocalDateTime startOfTodayInServerZone = NOW.toLocalDate().atStartOfDay(ZoneId.of("Asia/Seoul"))
			.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
		when(estimateRepository.countByUser_IdAndCreatedAtGreaterThanEqual(CUSTOMER_ID, startOfTodayInServerZone))
			.thenReturn(5L);

		assertError(EstimateErrorCode.DAILY_LIMIT_EXCEEDED,
			request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW))));

		when(estimateRepository.countByUser_IdAndCreatedAtGreaterThanEqual(CUSTOMER_ID, startOfTodayInServerZone))
			.thenReturn(4L);
		service.create(CUSTOMER_ID, request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW))));
		verify(estimateRepository).save(any(Estimate.class));
	}

	// 같은 샵에 활성 요청이 이미 2건 있으면 거절하고, 1건이면 받는지 확인합니다.
	@Test
	void limitsActiveRequestsToTheSameShopToTwo() {
		when(estimateResponseRepository.countActiveByUserAndShop(CUSTOMER_ID, SHOP_ID, NOW)).thenReturn(2L);

		assertError(EstimateErrorCode.SHOP_ACTIVE_LIMIT_EXCEEDED,
			request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW))));

		when(estimateResponseRepository.countActiveByUserAndShop(CUSTOMER_ID, SHOP_ID, NOW)).thenReturn(1L);
		service.create(CUSTOMER_ID, request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW))));
		verify(estimateResponseRepository).saveAll(anyList());
	}

	private static User user(long id) {
		User user = User.builder().authProvider(AuthProvider.KAKAO).providerUserId("user-" + id).build();
		ReflectionTestUtils.setField(user, "id", id);
		return user;
	}

	private void assertError(BaseErrorCode expected, EstimateCreateRequest request) {
		assertError(expected, CUSTOMER_ID, request);
	}

	private void assertError(BaseErrorCode expected, long userId, EstimateCreateRequest request) {
		CustomException exception = assertThrows(CustomException.class, () -> service.create(userId, request));
		assertEquals(expected, exception.getErrorCode());
		verify(estimateRepository, never()).save(any());
		verify(estimateResponseRepository, never()).saveAll(any());
		verifyNoInteractions(notificationService);
	}

	private Estimate savedEstimate() {
		ArgumentCaptor<Estimate> captor = ArgumentCaptor.forClass(Estimate.class);
		verify(estimateRepository).save(captor.capture());
		return captor.getValue();
	}

	private static Shop shop(ShopApprovalStatus approval, ShopStatus status, Map<DayOfWeek, DayHours> hours) {
		User owner = User.builder().authProvider(AuthProvider.KAKAO).providerUserId("owner").build();
		ReflectionTestUtils.setField(owner, "id", OWNER_ID);
		return Shop.builder().user(owner).shopName("민서네일").approvalStatus(approval).status(status)
			.businessHour(hours).build();
	}

	private static Map<DayOfWeek, DayHours> everyDay(int opens, int closes) {
		Map<DayOfWeek, DayHours> hours = new EnumMap<>(DayOfWeek.class);
		for (DayOfWeek day : DayOfWeek.values()) {
			hours.put(day, new DayHours(false, LocalTime.of(opens, 0), LocalTime.of(closes, 0)));
		}
		return hours;
	}

	private static PreferredSlot range(LocalDate date, int start, int end) {
		return PreferredSlot.range(date, LocalTime.of(start, 0), LocalTime.of(end, 0));
	}
}
