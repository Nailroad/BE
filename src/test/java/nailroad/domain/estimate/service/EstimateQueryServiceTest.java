package nailroad.domain.estimate.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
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
import nailroad.domain.estimate.code.EstimateErrorCode;
import nailroad.domain.estimate.dto.ShopEstimateDetailResponse;
import nailroad.domain.estimate.dto.ShopEstimateDetailResponse.Schedule;
import nailroad.domain.estimate.dto.ShopEstimateListResponse;
import nailroad.domain.estimate.dto.ShopEstimateListResponse.Item;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.EstimateListFilter;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.enums.SlotTimeType;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.estimate.repository.EstimateScheduleRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import org.springframework.test.util.ReflectionTestUtils;

class EstimateQueryServiceTest {

	private static final long OWNER_ID = 8L;
	private static final long SHOP_ID = 3L;
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 0);
	private static final LocalDate DAY = NOW.toLocalDate();

	private final EstimateResponseRepository responseRepository = mock(EstimateResponseRepository.class);
	private final EstimateScheduleRepository scheduleRepository = mock(EstimateScheduleRepository.class);
	private final ShopRepository shopRepository = mock(ShopRepository.class);
	private final CloudFrontImageUrlService imageUrlService = mock(CloudFrontImageUrlService.class);
	private final Clock clock = Clock.fixed(NOW.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
	private final EstimateQueryService service = new EstimateQueryService(responseRepository, scheduleRepository, shopRepository,
		imageUrlService, clock);

	private final Shop shop = mock(Shop.class);

	@BeforeEach
	void setUp() {
		User owner = mock(User.class);
		when(owner.getId()).thenReturn(OWNER_ID);
		when(shop.getUser()).thenReturn(owner);
		when(shopRepository.findById(SHOP_ID)).thenReturn(Optional.of(shop));
		when(imageUrlService.readUrl("estimates/x.jpg")).thenReturn("https://cdn.example/estimates/x.jpg");
	}

	// 목록 항목에 마스킹한 이름, 이미지 URL, 중복 없는 희망 날짜, 만료를 반영한 상태가 담기는지 확인합니다.
	@Test
	void mapsResponsesToListItems() {
		EstimateResponse expired = response(11L, EstimateResponseStatus.PENDING, NOW, "김서영",
			List.of(PreferredSlot.anyTime(DAY.plusDays(3)), PreferredSlot.anyTime(DAY.plusDays(1)),
				PreferredSlot.range(DAY.plusDays(1), java.time.LocalTime.of(10, 0), java.time.LocalTime.of(12, 0))));
		when(responseRepository.findShopPage(eq(SHOP_ID), eq(Long.MAX_VALUE), eq(NOW),
			eq(EstimateListFilter.ALL.getStatuses()), any()))
			.thenReturn(new SliceImpl<>(List.of(expired), PageRequest.ofSize(20), false));

		ShopEstimateListResponse result = service.getShopEstimates(OWNER_ID, SHOP_ID, null, null, null);

		Item item = result.items().getFirst();
		assertEquals(11L, item.estimateResponseId());
		assertEquals(EstimateResponseStatus.EXPIRED, item.status());
		assertEquals("김**", item.customerName());
		assertEquals("https://cdn.example/estimates/x.jpg", item.imageUrl());
		assertEquals(List.of(DAY.plusDays(1), DAY.plusDays(3)), item.preferredDates());
		assertFalse(result.hasNext());
		assertNull(result.nextCursor());
	}

	// 견적서를 보낸 뒤 만료 시각이 지난 응답 완료는 EXPIRED로, 만료 전이면 PROPOSED 그대로 보여주는지 확인합니다.
	@Test
	void showsExpiredProposalsAsExpired() {
		List<EstimateResponse> rows = List.of(
			response(21L, EstimateResponseStatus.PROPOSED, NOW, "이", List.of()),
			response(20L, EstimateResponseStatus.PROPOSED, NOW.plusMinutes(1), "박", List.of()));
		when(responseRepository.findShopPage(eq(SHOP_ID), eq(Long.MAX_VALUE), eq(NOW),
			eq(EstimateListFilter.ALL.getStatuses()), any()))
			.thenReturn(new SliceImpl<>(rows, PageRequest.ofSize(20), false));

		List<Item> items = service.getShopEstimates(OWNER_ID, SHOP_ID, null, null, null).items();

		assertEquals(List.of(EstimateResponseStatus.EXPIRED, EstimateResponseStatus.PROPOSED),
			items.stream().map(Item::status).toList());
	}

	// 다음 페이지가 있으면 마지막 항목의 ID를 nextCursor로 주는지 확인합니다.
	@Test
	void returnsLastIdAsNextCursor() {
		List<EstimateResponse> rows = List.of(
			response(30L, EstimateResponseStatus.PROPOSED, NOW.plusHours(1), "이", List.of()),
			response(29L, EstimateResponseStatus.PROPOSED, NOW.plusHours(1), "박", List.of()));
		when(responseRepository.findShopPage(eq(SHOP_ID), eq(31L), eq(NOW),
			eq(EstimateListFilter.PROPOSED.getStatuses()), any()))
			.thenReturn(new SliceImpl<>(rows, PageRequest.ofSize(2), true));

		ShopEstimateListResponse result = service.getShopEstimates(OWNER_ID, SHOP_ID, EstimateListFilter.PROPOSED,
			31L, 2);

		assertEquals(29L, result.nextCursor());
		verify(responseRepository).findShopPage(eq(SHOP_ID), eq(31L), eq(NOW),
			eq(EstimateListFilter.PROPOSED.getStatuses()), eq(PageRequest.ofSize(2)));
	}

	// 다른 사람의 샵이면 목록을 조회하지 않고 권한 오류를 내는지 확인합니다.
	@Test
	void rejectsNonOwner() {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.getShopEstimates(99L, SHOP_ID, null, null, null));

		assertEquals(ShopErrorCode.NOT_OWNER, exception.getErrorCode());
		verifyNoInteractions(responseRepository);
	}

	// 없는 샵이면 찾을 수 없다는 오류를 내는지 확인합니다.
	@Test
	void rejectsMissingShop() {
		when(shopRepository.findById(anyLong())).thenReturn(Optional.empty());

		CustomException exception = assertThrows(CustomException.class,
			() -> service.getShopEstimates(OWNER_ID, 404L, null, null, null));

		assertEquals(ShopErrorCode.NOT_FOUND, exception.getErrorCode());
	}

	// 페이지 크기나 커서가 범위를 벗어나면 잘못된 요청으로 막는지 확인합니다.
	@Test
	void rejectsInvalidPaging() {
		for (Runnable call : List.<Runnable>of(
			() -> service.getShopEstimates(OWNER_ID, SHOP_ID, null, null, 0),
			() -> service.getShopEstimates(OWNER_ID, SHOP_ID, null, null, 101),
			() -> service.getShopEstimates(OWNER_ID, SHOP_ID, null, 0L, null))) {
			CustomException exception = assertThrows(CustomException.class, call::run);
			assertEquals(GlobalErrorCode.BAD_REQUEST, exception.getErrorCode());
		}
		verifyNoInteractions(responseRepository);
	}

	// 성 한 글자만 남기고, 이름이 없으면 전부 가리는지 확인합니다.
	@Test
	void masksCustomerName() {
		assertEquals("김**", EstimateQueryService.maskName("김서영"));
		assertEquals("남**", EstimateQueryService.maskName(" 남궁민수 "));
		assertEquals("**", EstimateQueryService.maskName(null));
		assertEquals("**", EstimateQueryService.maskName(" "));
	}

	// 상세에 요청 내용, 날짜순 희망 일정, 만료를 반영한 상태가 담기고, 견적서를 보내기 전이면 proposal이 비는지 확인합니다.
	@Test
	void mapsPendingResponseToDetail() {
		PreferredSlot later = PreferredSlot.anyTime(DAY.plusDays(3));
		PreferredSlot earlier = PreferredSlot.range(DAY.plusDays(1), LocalTime.of(12, 0), LocalTime.of(15, 0));
		EstimateResponse pending = response(11L, EstimateResponseStatus.PENDING, NOW.plusHours(2), "김서영",
			List.of(later, earlier));
		ReflectionTestUtils.setField(pending.getEstimate(), "extensionRequired", false);
		ReflectionTestUtils.setField(pending.getEstimate(), "removalType", RemovalType.DIFFERENT_SALON);
		ReflectionTestUtils.setField(pending.getEstimate(), "customerRequest", "투명한 핑크 시럽네일");
		when(responseRepository.findShopDetail(11L, SHOP_ID)).thenReturn(Optional.of(pending));

		ShopEstimateDetailResponse detail = service.getShopEstimate(OWNER_ID, SHOP_ID, 11L);

		assertEquals(11L, detail.estimateResponseId());
		assertEquals(1011L, detail.estimateId());
		assertEquals(EstimateResponseStatus.PENDING, detail.status());
		assertEquals("김**", detail.customerName());
		assertEquals("https://cdn.example/estimates/x.jpg", detail.imageUrl());
		assertEquals(false, detail.extensionRequired());
		assertEquals(RemovalType.DIFFERENT_SALON, detail.removalType());
		assertEquals("투명한 핑크 시럽네일", detail.customerRequest());
		assertEquals(List.of(earlier, later), detail.preferredSlots());
		assertEquals(NOW.plusHours(2), detail.expiresAt());
		assertNull(detail.proposal());
		verify(scheduleRepository, never()).findAllWithDesigner(anyLong());
	}

	// 견적서를 보냈으면 가격, 소요 시간, 날짜별 예약 가능 일정과 디자이너가 담기는지 확인합니다.
	@Test
	void includesProposalWithSchedules() {
		EstimateResponse proposed = response(12L, EstimateResponseStatus.PENDING, NOW.plusHours(2), "이",
			List.of(PreferredSlot.anyTime(DAY.plusDays(1))));
		proposed.propose(68000, 90, "젤 제거 포함", NOW.minusHours(1));
		Designer designer = mock(Designer.class);
		when(designer.getId()).thenReturn(5L);
		when(designer.getName()).thenReturn("서연");
		LocalDateTime start = DAY.plusDays(1).atTime(12, 0);
		EstimateSchedule schedule = EstimateSchedule.builder().estimateResponse(proposed).designer(designer)
			.startsAt(start).endsAt(start.plusHours(3)).build();
		when(responseRepository.findShopDetail(12L, SHOP_ID)).thenReturn(Optional.of(proposed));
		when(scheduleRepository.findAllWithDesigner(12L)).thenReturn(List.of(schedule));

		ShopEstimateDetailResponse detail = service.getShopEstimate(OWNER_ID, SHOP_ID, 12L);

		assertEquals(EstimateResponseStatus.PROPOSED, detail.status());
		assertEquals(68000, detail.proposal().price());
		assertEquals(90, detail.proposal().durationMinutes());
		assertEquals("젤 제거 포함", detail.proposal().shopNote());
		assertEquals(NOW.minusHours(1), detail.proposal().respondedAt());
		assertEquals(List.of(new Schedule(DAY.plusDays(1), SlotTimeType.RANGE, LocalTime.of(12, 0), LocalTime.of(15, 0), 5L,
			"서연")),
			detail.proposal().schedules());
	}

	// 만료 시각이 지난 응답 대기는 상세에서도 EXPIRED로 보여주는지 확인합니다.
	@Test
	void showsExpiredDetailAsExpired() {
		EstimateResponse expired = response(13L, EstimateResponseStatus.PENDING, NOW, "박", List.of());
		when(responseRepository.findShopDetail(13L, SHOP_ID)).thenReturn(Optional.of(expired));

		assertEquals(EstimateResponseStatus.EXPIRED, service.getShopEstimate(OWNER_ID, SHOP_ID, 13L).status());
	}

	// 이 샵의 견적 응답이 아니면 찾을 수 없다는 오류를 내는지 확인합니다.
	@Test
	void rejectsDetailOfOtherShop() {
		when(responseRepository.findShopDetail(anyLong(), eq(SHOP_ID))).thenReturn(Optional.empty());

		CustomException exception = assertThrows(CustomException.class,
			() -> service.getShopEstimate(OWNER_ID, SHOP_ID, 77L));

		assertEquals(EstimateErrorCode.NOT_FOUND, exception.getErrorCode());
	}

	// 다른 사람의 샵이면 상세를 조회하지 않고 권한 오류를 내는지 확인합니다.
	@Test
	void rejectsDetailForNonOwner() {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.getShopEstimate(99L, SHOP_ID, 11L));

		assertEquals(ShopErrorCode.NOT_OWNER, exception.getErrorCode());
		verifyNoInteractions(responseRepository, scheduleRepository);
	}

	private EstimateResponse response(long id, EstimateResponseStatus status, LocalDateTime expiresAt, String name,
			List<PreferredSlot> slots) {
		User customer = mock(User.class);
		when(customer.getName()).thenReturn(name);
		Estimate estimate = Estimate.builder().user(customer).estimateImageUrl("estimates/x.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(slots).expiresAt(expiresAt)
			.removalType(RemovalType.NONE).build();
		ReflectionTestUtils.setField(estimate, "id", id + 1000);
		ReflectionTestUtils.setField(estimate, "createdAt", NOW.minusMinutes(10));
		EstimateResponse response = EstimateResponse.builder().estimate(estimate).shop(shop).status(status)
			.expiresAt(expiresAt).build();
		ReflectionTestUtils.setField(response, "id", id);
		return response;
	}
}
