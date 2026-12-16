package nailroad.domain.estimate.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import nailroad.domain.estimate.dto.ShopEstimateListResponse;
import nailroad.domain.estimate.dto.ShopEstimateListResponse.Item;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.EstimateListFilter;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.code.ShopErrorCode;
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
	private final ShopRepository shopRepository = mock(ShopRepository.class);
	private final CloudFrontImageUrlService imageUrlService = mock(CloudFrontImageUrlService.class);
	private final Clock clock = Clock.fixed(NOW.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
	private final EstimateQueryService service = new EstimateQueryService(responseRepository, shopRepository,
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
