package nailroad.domain.shop.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import nailroad.domain.notification.event.OpsMessageEvent;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.dto.request.ShopRegistrationRequest;
import nailroad.domain.shop.dto.request.ShopUpdateRequest;
import nailroad.domain.shop.dto.response.ShopQueryResponse.DetailResponse;
import nailroad.domain.shop.dto.response.ShopUpdateResponse;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.Shop.ShopEvent;
import nailroad.domain.shop.entity.ShopPrice;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.enums.ShopEventDiscountType;
import nailroad.domain.shop.enums.ShopStatus;
import nailroad.domain.shop.integration.AddressClient;
import nailroad.domain.shop.integration.AddressClient.Coordinates;
import nailroad.domain.shop.repository.ShopPriceRepository;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ShopServiceTest {

	private final EntityManager entityManager = mock(EntityManager.class);
	private final ShopRepository shops = mock(ShopRepository.class);
	private final ShopPriceRepository prices = mock(ShopPriceRepository.class);
	private final AddressClient addresses = mock(AddressClient.class);
	private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
	private final ShopService service = new ShopService(entityManager, shops, prices, addresses,
		new TransactionTemplate(mock(PlatformTransactionManager.class)), eventPublisher);
	private final User user = mock(User.class);
	private final ShopRegistrationRequest request = new ShopRegistrationRequest(
		"민서네일", "010-0000-0000", "02-123-4567", "국민은행", "12345678901234", "김민서", "서울특별시 마포구 양화로 123",
		"2층");

	@BeforeEach
	void setUp() {
		when(entityManager.find(User.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(user);
		when(shops.save(any(Shop.class))).thenAnswer(invocation -> invocation.getArgument(0));
	}

	// 조회한 좌표를 신청자와 연결된 신규 샵에 전달하고, 운영팀에 새 입점 신청을 알리는지 확인한다.
	@Test
	void registersShopWithResolvedCoordinates() {
		Coordinates point = new Coordinates(new BigDecimal("37.5567300"), new BigDecimal("126.9239600"));
		when(addresses.lookup(request.shopAddress())).thenReturn(Optional.of(point));

		service.register(7L, request);

		ArgumentCaptor<Shop> captor = ArgumentCaptor.forClass(Shop.class);
		verify(shops).save(captor.capture());
		assertSame(user, captor.getValue().getUser());
		assertEquals(point.latitude(), captor.getValue().getLatitude());
		assertEquals(point.longitude(), captor.getValue().getLongitude());
		verify(eventPublisher).publishEvent(new OpsMessageEvent("""
			**새 입점 신청이 왔어요**
			샵: 민서네일"""));
	}

	// 좌표 조회에 실패해도 PENDING 상태로 접수하는지 확인한다.
	@Test
	void acceptsApplicationWhenCoordinatesAreUnavailable() {
		when(addresses.lookup(request.shopAddress())).thenReturn(Optional.empty());

		var response = service.register(7L, request);

		ArgumentCaptor<Shop> captor = ArgumentCaptor.forClass(Shop.class);
		verify(shops).save(captor.capture());
		assertEquals(ShopApprovalStatus.PENDING, response.approvalStatus());
		assertNull(captor.getValue().getLatitude());
		assertNull(captor.getValue().getLongitude());
	}

	// 심사 중·승인된 동일 샵이 있으면 좌표 조회와 저장 전에 중복 오류를 반환하는지 확인한다.
	@Test
	void rejectsDuplicateApplication() {
		when(shops.existsByUser_IdAndShopNameAndShopAddressAndApprovalStatusInAndDeletedAtIsNull(
			7L, request.shopName(), request.shopAddress(),
			Set.of(ShopApprovalStatus.PENDING, ShopApprovalStatus.APPROVED))).thenReturn(true);

		CustomException exception = assertThrows(CustomException.class, () -> service.register(7L, request));

		assertEquals(ShopErrorCode.DUPLICATE_REGISTRATION, exception.getErrorCode());
		verify(shops, never()).save(any());
		verifyNoInteractions(addresses);
	}

	// 매장 소개·이벤트를 바꾸고, 가격 정보를 지운 뒤 요청 순서대로 다시 저장하는지 확인한다.
	@Test
	void updatesIntroductionEventsAndReplacesPrices() {
		Shop shop = approvedShop();
		List<ShopEvent> events = List.of(
			new ShopEvent("첫방문 할인", ShopEventDiscountType.PERCENT, 10, "중복 불가"),
			new ShopEvent("수험생 할인", ShopEventDiscountType.AMOUNT, 5000, null));
		ShopUpdateRequest updateRequest = new ShopUpdateRequest(null, null, null, null, null,
			"편안한 분위기의 매장입니다.", events,
			List.of(new ShopUpdateRequest.Price("기본 젤네일", 68000), new ShopUpdateRequest.Price("자석젤", 78000)));
		ShopPrice saved = ShopPrice.builder().shop(shop).serviceName("기본 젤네일").servicePrice(68000).build();
		ReflectionTestUtils.setField(saved, "id", 31L);
		when(prices.findAllByShop_IdOrderByIdAsc(13L)).thenReturn(List.of(saved));

		ShopUpdateResponse response = service.update(7L, 13L, updateRequest);

		@SuppressWarnings("unchecked")
		ArgumentCaptor<List<ShopPrice>> captor = ArgumentCaptor.forClass(List.class);
		var order = inOrder(prices);
		order.verify(prices).deleteAllByShopId(13L);
		order.verify(prices).saveAll(captor.capture());
		assertEquals(List.of("기본 젤네일", "자석젤"), captor.getValue().stream().map(ShopPrice::getServiceName).toList());
		assertEquals(List.of(68000, 78000), captor.getValue().stream().map(ShopPrice::getServicePrice).toList());
		assertTrue(captor.getValue().stream().allMatch(price -> price.getShop() == shop));
		assertEquals("편안한 분위기의 매장입니다.", shop.getIntroduction());
		assertEquals(events, shop.getEvents());
		assertEquals(events, response.events());
		assertEquals(List.of(new DetailResponse.Price(31L, "기본 젤네일", 68000)), response.prices());
	}

	// 가격 정보를 보내지 않으면 기존 가격을 지우지 않고 그대로 응답하는지 확인한다.
	@Test
	void keepsPricesWhenNotRequested() {
		Shop shop = approvedShop();
		ShopUpdateRequest updateRequest = new ShopUpdateRequest(null, null, ShopStatus.OPERATING, null, null,
			null, null, null);
		ShopPrice existing = ShopPrice.builder().shop(shop).serviceName("원컬러").servicePrice(55000).build();
		ReflectionTestUtils.setField(existing, "id", 40L);
		when(prices.findAllByShop_IdOrderByIdAsc(13L)).thenReturn(List.of(existing));

		ShopUpdateResponse response = service.update(7L, 13L, updateRequest);

		verify(prices, never()).deleteAllByShopId(anyLong());
		verify(prices, never()).saveAll(any());
		assertEquals(ShopStatus.OPERATING, shop.getStatus());
		assertEquals(List.of(new DetailResponse.Price(40L, "원컬러", 55000)), response.prices());
	}

	// 삭제한 샵은 소유자도 수정할 수 없는지 확인한다.
	@Test
	void rejectsUpdateOfDeletedShop() {
		approvedShop().delete(LocalDateTime.now());

		CustomException exception = assertThrows(CustomException.class,
			() -> service.update(7L, 13L, new ShopUpdateRequest(null, null, null, null, null, null, null, null)));

		assertEquals(ShopErrorCode.NOT_FOUND, exception.getErrorCode());
	}

	private Shop approvedShop() {
		when(user.getId()).thenReturn(7L);
		Shop shop = Shop.builder()
			.user(user)
			.shopName("민서네일")
			.approvalStatus(ShopApprovalStatus.APPROVED)
			.status(ShopStatus.PAUSED)
			.businessHour(Map.of(DayOfWeek.MONDAY, new Shop.DayHours(true, null, null)))
			.build();
		ReflectionTestUtils.setField(shop, "id", 13L);
		when(entityManager.find(Shop.class, 13L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(shop);
		return shop;
	}
}
