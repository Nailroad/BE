package nailroad.domain.estimate.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.repository.EstimateRepository;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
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
import org.springframework.test.util.ReflectionTestUtils;

class EstimateServiceTest {

	private static final long CUSTOMER_ID = 7L;
	private static final long OWNER_ID = 8L;
	private static final long SHOP_ID = 3L;
	private static final long DESIGN_ID = 12L;
	/** 2026-12-01(화) 15:00 KST */
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 0);
	private static final LocalDate TOMORROW = NOW.toLocalDate().plusDays(1);
	private static final String UPLOADED_KEY = "estimates/7/123e4567-e89b-12d3-a456-426614174000.jpg";

	private final EstimateRepository estimateRepository = mock(EstimateRepository.class);
	private final EstimateResponseRepository estimateResponseRepository = mock(EstimateResponseRepository.class);
	private final DesignRepository designRepository = mock(DesignRepository.class);
	private final ShopRepository shopRepository = mock(ShopRepository.class);
	private final UserRepository userRepository = mock(UserRepository.class);
	private final Clock clock = Clock.fixed(NOW.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
	private final EstimateService service = new EstimateService(estimateRepository, estimateResponseRepository,
		designRepository, shopRepository, userRepository, clock, 24);

	private Shop shop;
	private Design design;

	@BeforeEach
	void setUp() {
		shop = shop(ShopApprovalStatus.APPROVED, ShopStatus.OPERATING, everyDay(10, 20));
		design = Design.builder().shop(shop).name("glitter").designImageUrl("designs/glitter.jpg").build();
		when(shopRepository.findById(SHOP_ID)).thenReturn(Optional.of(shop));
		when(designRepository.findById(DESIGN_ID)).thenReturn(Optional.of(design));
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
		assertEquals(NOW.plusHours(24), estimate.getExpiresAt());
		assertEquals("손톱이 짧아요", estimate.getCustomerRequest());

		ArgumentCaptor<EstimateResponse> responseCaptor = ArgumentCaptor.forClass(EstimateResponse.class);
		verify(estimateResponseRepository).save(responseCaptor.capture());
		assertSame(shop, responseCaptor.getValue().getShop());
		assertEquals(EstimateResponseStatus.PENDING, responseCaptor.getValue().getStatus());

		assertEquals(new EstimateCreateResponse(100L, NOW.plusHours(24), 1), response);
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
		when(designRepository.findById(DESIGN_ID)).thenReturn(Optional.empty());

		assertError(DesignErrorCode.DESIGN_NOT_FOUND, request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW))));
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

	// 같은 날짜를 두 번 고르면 거절하는지 확인합니다.
	@Test
	void rejectsDuplicateDates() {
		assertError(EstimateErrorCode.DUPLICATE_SLOT_DATE,
			request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW), range(TOMORROW, 13, 17))));
	}

	// 시간 지정은 1시간 단위만 받는지 확인합니다.
	@Test
	void requiresWholeHourRanges() {
		PreferredSlot halfHour = PreferredSlot.range(TOMORROW, LocalTime.of(13, 30), LocalTime.of(15, 0));

		assertError(EstimateErrorCode.INVALID_SLOT_TIME, request(DESIGN_ID, null, List.of(halfHour)));
	}

	// 승인되지 않았거나 영업 중이 아닌 샵에는 요청할 수 없는지 확인합니다.
	@Test
	void rejectsShopsThatCannotReceiveEstimates() {
		List<PreferredSlot> slots = List.of(PreferredSlot.anyTime(TOMORROW));

		when(shopRepository.findById(SHOP_ID))
			.thenReturn(Optional.of(shop(ShopApprovalStatus.PENDING, ShopStatus.OPERATING, everyDay(10, 20))));
		assertError(EstimateErrorCode.SHOP_NOT_AVAILABLE, request(DESIGN_ID, null, slots));

		when(shopRepository.findById(SHOP_ID))
			.thenReturn(Optional.of(shop(ShopApprovalStatus.APPROVED, ShopStatus.PAUSED, everyDay(10, 20))));
		assertError(EstimateErrorCode.SHOP_NOT_AVAILABLE, request(DESIGN_ID, null, slots));

		when(shopRepository.findById(SHOP_ID)).thenReturn(Optional.empty());
		assertError(EstimateErrorCode.SHOP_NOT_AVAILABLE, request(DESIGN_ID, null, slots));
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
		when(shopRepository.findById(SHOP_ID))
			.thenReturn(Optional.of(shop(ShopApprovalStatus.APPROVED, ShopStatus.OPERATING, closedOnTomorrow)));
		assertError(EstimateErrorCode.OUTSIDE_BUSINESS_HOURS,
			request(DESIGN_ID, null, List.of(PreferredSlot.anyTime(TOMORROW))));
	}

	// 지정샵 요청에 샵을 고르지 않으면 거절하는지 확인합니다.
	@Test
	void requiresShopForSingleRequest() {
		EstimateCreateRequest withoutShop = new EstimateCreateRequest(DESIGN_ID, null, EstimateRequestType.SINGLE,
			null, null, null, null, null, List.of(PreferredSlot.anyTime(TOMORROW)), false, RemovalType.NONE, null);

		assertError(EstimateErrorCode.TARGET_REQUIRED, withoutShop);
	}

	// 여러 샵 요청은 아직 지원하지 않는다고 응답하는지 확인합니다.
	@Test
	void regionRequestIsNotSupportedYet() {
		EstimateCreateRequest region = new EstimateCreateRequest(DESIGN_ID, null, EstimateRequestType.REGION,
			null, null, null, null, 3, List.of(PreferredSlot.anyTime(TOMORROW)), false, RemovalType.NONE, null);

		assertError(EstimateErrorCode.REGION_NOT_SUPPORTED, region);
	}

	private EstimateCreateRequest request(Long designId, String imageKey, List<PreferredSlot> slots) {
		return new EstimateCreateRequest(designId, imageKey, EstimateRequestType.SINGLE, SHOP_ID,
			null, null, null, null, slots, false, RemovalType.SAME_SALON, " 손톱이 짧아요 ");
	}

	private void assertError(BaseErrorCode expected, EstimateCreateRequest request) {
		assertError(expected, CUSTOMER_ID, request);
	}

	private void assertError(BaseErrorCode expected, long userId, EstimateCreateRequest request) {
		CustomException exception = assertThrows(CustomException.class, () -> service.create(userId, request));
		assertEquals(expected, exception.getErrorCode());
		verify(estimateResponseRepository, never()).save(any());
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
