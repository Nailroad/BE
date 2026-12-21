package nailroad.domain.admin.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import nailroad.domain.admin.dto.request.EventCreateRequest;
import nailroad.domain.admin.dto.request.EventUpdateRequest;
import nailroad.domain.admin.dto.response.AdminEventQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminEventQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.AdminImage;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.event.code.EventErrorCode;
import nailroad.domain.event.entity.Event;
import nailroad.domain.event.repository.EventRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.Shop.DayHours;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringJUnitConfig(AdminEventPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class AdminEventPersistenceTest {

	private static final String CDN = "https://cdn.nailroad.test";
	private static final String IMAGE_KEY = "events/0b7a1f4e-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg";
	private static final String DETAIL_KEY = "events/22222222-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg";
	private static final String SECOND_DETAIL_KEY = "events/33333333-3c52-4d8a-9f0e-6a1b2c3d4e5f.png";
	private static final LocalDate START = LocalDate.of(2026, 12, 20);
	private static final LocalDate END = LocalDate.of(2026, 12, 31);

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "admin_event_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
		// 네이티브 쿼리(findPublicShop)는 default_schema를 따르지 않으므로, 커넥션의 search_path도 격리 스키마로 맞춘다.
		registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO " + schema);
	}

	@Autowired
	private AdminEventService service;
	@Autowired
	private EventRepository events;
	@Autowired
	private ShopRepository shops;
	@Autowired
	private UserRepository users;

	@AfterEach
	void cleanUp() {
		events.deleteAll();
		shops.deleteAll();
		users.deleteAll();
	}

	// 배너를 등록하면 앞뒤 공백을 뺀 제목, 배너 이미지, 보낸 순서대로의 상세 이미지까지 목록에 보이는지 확인한다.
	@Test
	void createsEvent() {
		Long eventId = service.create(new EventCreateRequest(" 오픈 이벤트 ", IMAGE_KEY,
			List.of(DETAIL_KEY, SECOND_DETAIL_KEY), START, END, 1, true, null))
			.eventId();

		assertEquals(new ListResponse(1, List.of(new Item(eventId, "오픈 이벤트", CDN + "/" + IMAGE_KEY,
			List.of(detailImage(DETAIL_KEY), detailImage(SECOND_DETAIL_KEY)), START, END, 1, true, null))), service.getList(null));
	}

	// 목록은 노출 순서대로, 순서가 같으면 최근 등록순으로 보여주고, 공개 여부로 거를 수 있는지 확인한다.
	@Test
	void listsInDisplayOrderAndFiltersByVisibility() {
		Long last = save(2, true);
		Long olderFirst = save(1, false);
		Long newerFirst = save(1, true);

		assertEquals(List.of(newerFirst, olderFirst, last), ids(service.getList(null)));
		assertEquals(List.of(newerFirst, last), ids(service.getList(true)));
		assertEquals(List.of(olderFirst), ids(service.getList(false)));
		assertEquals(2, service.getList(true).totalCount());
	}

	// 모든 항목을 보내 수정하면 새 값으로 바뀌고, 다른 배너는 그대로인지 확인한다. 상세 이미지는 보낸 목록으로 통째로 바뀐다.
	@Test
	void updatesEvent() {
		Long eventId = save(1, true);
		Long other = save(5, true);
		String newImageKey = "events/11111111-3c52-4d8a-9f0e-6a1b2c3d4e5f.png";

		service.update(eventId, new EventUpdateRequest(" 새 제목 ", newImageKey, List.of(SECOND_DETAIL_KEY), START.plusDays(1),
			END.plusDays(1), 9, false, null));

		assertEquals(List.of(new Item(eventId, "새 제목", CDN + "/" + newImageKey, List.of(detailImage(SECOND_DETAIL_KEY)),
			START.plusDays(1), END.plusDays(1), 9, false, null)), service.getList(false).events());
		assertEquals(List.of(other), ids(service.getList(true)));
	}

	// 일부 항목만 보내면 나머지는 기존 값을 유지하는지 확인한다. 종료일을 시작일과 같게 해 하루만 노출할 수도 있다.
	@Test
	void keepsUnsentFields() {
		Long eventId = save(1, true);

		service.update(eventId, new EventUpdateRequest("새 제목", null, null, null, null, null, null, null));
		service.update(eventId, new EventUpdateRequest(null, null, null, null, START, null, null, null));

		assertEquals(List.of(new Item(eventId, "새 제목", CDN + "/" + IMAGE_KEY, List.of(detailImage(DETAIL_KEY)), START, START,
			1, true, null)),
			service.getList(null).events());
	}

	// 종료일이 시작일보다 빠르면 등록하지 않고, 종료일만 보내 수정해도 기존 시작일과 비교해 막는지 확인한다.
	@Test
	void refusesReversedPeriod() {
		Long eventId = save(1, true);
		List<Item> before = service.getList(null).events();
		EventCreateRequest create = new EventCreateRequest("새 제목", IMAGE_KEY, List.of(DETAIL_KEY), START, START.minusDays(1), 1,
			true, null);
		EventUpdateRequest update = new EventUpdateRequest(null, null, null, null, START.minusDays(1), null, null, null);

		assertEquals(EventErrorCode.INVALID_PERIOD,
			assertThrows(CustomException.class, () -> service.create(create)).getErrorCode());
		assertEquals(EventErrorCode.INVALID_PERIOD,
			assertThrows(CustomException.class, () -> service.update(eventId, update)).getErrorCode());
		assertEquals(before, service.getList(null).events());
	}

	// 이동할 샵을 정해 등록하고, 다른 샵으로 바꾸거나 0을 보내 연결을 끊을 수 있는지 확인한다. 다른 항목만 수정하면 그대로다.
	@Test
	void linksShop() {
		Long shopId = saveShop(ShopApprovalStatus.APPROVED);
		Long otherShopId = saveShop(ShopApprovalStatus.APPROVED);
		Long eventId = service.create(createRequest(shopId)).eventId();
		assertEquals(shopId, linkedShopId());

		service.update(eventId, new EventUpdateRequest("새 제목", null, null, null, null, null, null, null));
		assertEquals(shopId, linkedShopId());

		service.update(eventId, linkRequest(otherShopId));
		assertEquals(otherShopId, linkedShopId());

		service.update(eventId, linkRequest(0L));
		assertNull(linkedShopId());
	}

	// 고객에게 공개되지 않은 샵은 등록할 때도 수정할 때도 연결할 수 없는지 확인한다.
	@Test
	void refusesPrivateShop() {
		Long shopId = saveShop(ShopApprovalStatus.PENDING);
		Long eventId = save(1, true);

		assertEquals(ShopErrorCode.NOT_FOUND,
			assertThrows(CustomException.class, () -> service.create(createRequest(shopId))).getErrorCode());
		assertEquals(ShopErrorCode.NOT_FOUND,
			assertThrows(CustomException.class, () -> service.update(eventId, linkRequest(shopId))).getErrorCode());
	}

	// 배너를 삭제하면 그 배너만 사라지는지 확인한다.
	@Test
	void deletesEvent() {
		Long eventId = save(1, true);
		Long other = save(2, true);

		service.delete(eventId);

		assertEquals(List.of(other), ids(service.getList(null)));
	}

	// 없는 배너는 수정하거나 삭제할 수 없는지 확인한다.
	@Test
	void refusesUnknownEvent() {
		EventUpdateRequest request = new EventUpdateRequest("새 제목", null, null, null, null, null, null, null);

		assertEquals(EventErrorCode.NOT_FOUND,
			assertThrows(CustomException.class, () -> service.update(1_000L, request)).getErrorCode());
		assertEquals(EventErrorCode.NOT_FOUND,
			assertThrows(CustomException.class, () -> service.delete(1_000L)).getErrorCode());
	}

	private AdminImage detailImage(String imageKey) {
		return new AdminImage(imageKey, CDN + "/" + imageKey);
	}

	private Long save(int displayOrder, boolean visible) {
		return events.save(Event.builder().title("오픈 이벤트").eventImageUrl(IMAGE_KEY).detailImageKeys(List.of(DETAIL_KEY))
			.startDate(START).endDate(END).displayOrder(displayOrder).visible(visible).build()).getId();
	}

	private Long saveShop(ShopApprovalStatus approvalStatus) {
		User owner = users.save(User.builder().authProvider(AuthProvider.KAKAO)
			.providerUserId(UUID.randomUUID().toString()).build());
		return shops.save(Shop.builder().user(owner).shopName("민서네일").approvalStatus(approvalStatus)
			.businessHour(Map.of(DayOfWeek.MONDAY, new DayHours(true, null, null)))
			.shopImage(List.of("shops/1.jpg")).build()).getId();
	}

	private EventCreateRequest createRequest(Long shopId) {
		return new EventCreateRequest("오픈 이벤트", IMAGE_KEY, List.of(DETAIL_KEY), START, END, 1, true, shopId);
	}

	private EventUpdateRequest linkRequest(Long shopId) {
		return new EventUpdateRequest(null, null, null, null, null, null, null, shopId);
	}

	private Long linkedShopId() {
		return service.getList(null).events().getFirst().shopId();
	}

	private List<Long> ids(ListResponse response) {
		return response.events().stream().map(Item::eventId).toList();
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	// 샵 리뷰(ShopReview)가 예약을 참조하므로 예약과 견적, 디자인 엔티티도 함께 등록한다.
	@EntityScan(basePackageClasses = {Event.class, Shop.class, User.class, Reservation.class, Estimate.class,
		Design.class})
	@EnableJpaRepositories(basePackageClasses = {EventRepository.class, ShopRepository.class, UserRepository.class})
	@Import({AdminEventService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {

		@Bean
		CloudFrontImageUrlService cloudFrontImageUrlService() {
			return new CloudFrontImageUrlService(CDN);
		}
	}
}
