package nailroad.domain.estimate.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import nailroad.domain.estimate.code.EstimateErrorCode;
import nailroad.domain.estimate.dto.EstimateCandidateShopResponse;
import nailroad.domain.estimate.dto.EstimateCandidateShopResponse.Item;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.Shop.DayHours;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.enums.ShopStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class EstimateCandidateServiceTest {

	private static final long CUSTOMER_ID = 7L;
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 0);
	/** 강남역 */
	private static final BigDecimal LAT = new BigDecimal("37.4979000");
	private static final BigDecimal LNG = new BigDecimal("127.0276000");

	private final ShopRepository shopRepository = mock(ShopRepository.class);
	private final EstimateResponseRepository estimateResponseRepository = mock(EstimateResponseRepository.class);
	private final Clock clock = Clock.fixed(NOW.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
	private final EstimateCandidateService service = new EstimateCandidateService(shopRepository,
		estimateResponseRepository, new CloudFrontImageUrlService("https://cdn.example.com"), clock);

	// 가까운 순으로 정렬하고, 거리·이미지 URL·영업시간을 채우며, 활성 요청 2건인 샵은 requestable=false로 표시하는지 확인합니다.
	@Test
	void listsCandidatesNearestFirstAndMarksShopsAtTheActiveLimit() {
		Shop far = shop(21L, LAT.add(new BigDecimal("0.0100000")));
		Shop near = shop(22L, LAT.add(new BigDecimal("0.0050000")));
		when(shopRepository.findEstimateCandidatesInRadius(CUSTOMER_ID, LAT, LNG, 1.5)).thenReturn(List.of(far, near));
		when(estimateResponseRepository.findShopIdsAtActiveLimit(CUSTOMER_ID, List.of(21L, 22L), NOW, 2))
			.thenReturn(Set.of(21L));

		List<Item> shops = service.findCandidates(CUSTOMER_ID, LAT, LNG, 1.5).shops();

		assertEquals(List.of(22L, 21L), shops.stream().map(Item::shopId).toList());
		// 위도 0.005도 ≈ 0.56km, 0.01도 ≈ 1.11km
		assertEquals(0.56, shops.get(0).distanceKm());
		assertEquals(1.11, shops.get(1).distanceKm());
		assertTrue(shops.get(0).requestable());
		assertFalse(shops.get(1).requestable());
		assertEquals(List.of("https://cdn.example.com/shops/22/a.jpg"), shops.get(0).imageUrls());
		assertEquals(everyDay(), shops.get(0).businessHours());
	}

	// 후보가 없으면 빈 목록을 돌려주고, 활성 요청 한도는 조회하지 않는지 확인합니다.
	@Test
	void returnsEmptyListWithoutCheckingLimitsWhenNoShopIsNearby() {
		when(shopRepository.findEstimateCandidatesInRadius(CUSTOMER_ID, LAT, LNG, 1.0)).thenReturn(List.of());

		assertEquals(new EstimateCandidateShopResponse(List.of()), service.findCandidates(CUSTOMER_ID, LAT, LNG, 1.0));
		verify(estimateResponseRepository, never()).findShopIdsAtActiveLimit(any(), any(), any(), anyLong());
	}

	// 위치가 없으면 TARGET_REQUIRED, 반경이 0.5/1/1.5가 아니면 INVALID_RADIUS로 거절하고 조회하지 않는지 확인합니다.
	@Test
	void validatesLocationAndRadius() {
		assertError(EstimateErrorCode.TARGET_REQUIRED, null, LNG, 1.5);
		assertError(EstimateErrorCode.TARGET_REQUIRED, LAT, null, 1.5);
		assertError(EstimateErrorCode.INVALID_RADIUS, LAT, LNG, null);
		assertError(EstimateErrorCode.INVALID_RADIUS, LAT, LNG, 3.0);
		verify(shopRepository, never()).findEstimateCandidatesInRadius(any(), any(), any(), anyDouble());
	}

	private void assertError(EstimateErrorCode expected, BigDecimal lat, BigDecimal lng, Double radiusKm) {
		CustomException exception = assertThrows(CustomException.class,
			() -> service.findCandidates(CUSTOMER_ID, lat, lng, radiusKm));
		assertEquals(expected, exception.getErrorCode());
	}

	private static Shop shop(long id, BigDecimal latitude) {
		Shop shop = Shop.builder().shopName("샵" + id).shopAddress("서울 강남구")
			.latitude(latitude).longitude(LNG).businessHour(everyDay())
			.shopImage(List.of("shops/" + id + "/a.jpg"))
			.approvalStatus(ShopApprovalStatus.APPROVED).status(ShopStatus.OPERATING).build();
		ReflectionTestUtils.setField(shop, "id", id);
		return shop;
	}

	private static Map<DayOfWeek, DayHours> everyDay() {
		Map<DayOfWeek, DayHours> hours = new EnumMap<>(DayOfWeek.class);
		for (DayOfWeek day : DayOfWeek.values()) {
			hours.put(day, new DayHours(false, LocalTime.of(10, 0), LocalTime.of(20, 0)));
		}
		return hours;
	}
}
