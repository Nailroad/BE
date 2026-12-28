package nailroad.domain.shop.service;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import nailroad.domain.admin.service.AdminDesignService;
import nailroad.domain.admin.service.AdminShopService;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignLike;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.design.service.ShopDesignService;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.estimate.service.EstimateAnswerService;
import nailroad.domain.event.entity.Event;
import nailroad.domain.event.repository.EventRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.image.service.ImageUploadUrlService;
import nailroad.domain.notification.repository.NotificationRepository;
import nailroad.domain.notification.service.NotificationService;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.dto.request.DesignerRegistrationRequest;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.Shop.DayHours;
import nailroad.domain.shop.entity.ShopLike;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.enums.ShopStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.domain.user.service.MyLikeService;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.config.ClockConfig;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 샵을 삭제하면 고객, 사장님, 관리자 기능에서 모두 빠지고 지난 기록은 남는지 실제 PostgreSQL에서 확인한다. */
@SpringJUnitConfig(ShopDeletionPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true",
	"app.cloudfront.base-url=https://cdn.example.com",
	"app.s3.bucket=test-bucket"
})
class ShopDeletionPersistenceTest {

	private static final LocalDateTime TOMORROW = LocalDate.now(ClockConfig.SERVICE_ZONE).plusDays(1).atTime(13, 0);

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "shop_deletion_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
		// 네이티브 쿼리는 default_schema를 따르지 않으므로, 커넥션의 search_path도 격리 스키마로 맞춘다.
		registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO " + schema);
	}

	@Autowired
	private ShopDeletionService service;
	@Autowired
	private ShopRepository shops;
	@Autowired
	private DesignRepository designs;
	@Autowired
	private OwnerShopService ownerShopService;
	@Autowired
	private DesignerService designerService;
	@Autowired
	private ShopDesignService shopDesignService;
	@Autowired
	private ShopLikeService shopLikeService;
	@Autowired
	private MyLikeService myLikeService;
	@Autowired
	private EstimateAnswerService estimateAnswerService;
	@Autowired
	private AdminShopService adminShopService;
	@Autowired
	private AdminDesignService adminDesignService;
	@Autowired
	private ImageUploadUrlService imageUploadUrlService;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@MockitoBean
	private S3Presigner presigner;

	private User owner;
	private User customer;
	private Shop shop;
	private Shop otherShop;

	@BeforeEach
	void setUp() {
		owner = user();
		customer = user();
		shop = shop(owner, ShopApprovalStatus.APPROVED);
		otherShop = shop(user(), ShopApprovalStatus.APPROVED);
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("Event", "ShopLike", "DesignLike", "Notification",
				"Reservation", "EstimateSchedule", "EstimateResponse", "Estimate", "Designer", "Design", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 삭제한 샵과 그 샵의 디자인만 고객 조회와 찜 목록에서 빠지고, 샵 행은 삭제 시각과 함께 남는지 확인한다.
	@Test
	void hidesOnlyDeletedShopFromCustomers() {
		Design design = like(shop);
		Design otherDesign = like(otherShop);

		service.delete(owner.getId(), shop.getId());

		assertNotNull(reload(Shop.class, shop.getId()).getDeletedAt());
		assertTrue(shops.findPublicShop(shop.getId()).isEmpty());
		assertTrue(shops.findPublicShop(otherShop.getId()).isPresent());
		assertTrue(designs.findByIdAndVisibleTrueAndDeletedAtIsNull(design.getId()).isEmpty());
		assertTrue(designs.findByIdAndVisibleTrueAndDeletedAtIsNull(otherDesign.getId()).isPresent());
		var shopLikes = myLikeService.getShopLikes(customer.getId(), null, null);
		assertEquals(List.of(otherShop.getId()), shopLikes.items().stream().map(item -> item.shopId()).toList());
		assertEquals(1, shopLikes.totalCount());
		var designLikes = myLikeService.getDesignLikes(customer.getId(), null, null);
		assertEquals(List.of(otherDesign.getId()), designLikes.items().stream().map(item -> item.designId()).toList());
		assertEquals(1, designLikes.totalCount());
	}

	// 삭제한 샵은 내 샵과 입점 신청 목록에서 빠지고, 샵을 찾는 사장님과 관리자 기능이 모두 거절하는지 확인한다.
	@Test
	void excludesDeletedShopFromOwnerAndAdminFeatures() {
		EstimateResponse response = response(shop, EstimateResponseStatus.PENDING, TOMORROW);

		service.delete(owner.getId(), shop.getId());

		assertNull(ownerShopService.getMyShop(owner.getId()));
		assertEquals(List.of(otherShop.getId()),
			adminShopService.getList(null).shops().stream().map(item -> item.shopId()).toList());
		assertEquals(1, adminShopService.getList(ShopApprovalStatus.APPROVED).totalCount());
		Long ownerId = owner.getId();
		Long shopId = shop.getId();
		assertNotFound(() -> designerService.register(ownerId, shopId,
			new DesignerRegistrationRequest("서연", null, null, null)));
		assertNotFound(() -> shopDesignService.getDesigns(ownerId, shopId));
		assertNotFound(() -> shopDesignService.changeOrder(ownerId, shopId, List.of()));
		assertNotFound(() -> estimateAnswerService.decline(ownerId, shopId, response.getId(), "일정이 어려워요"));
		assertNotFound(() -> shopLikeService.like(customer.getId(), shopId));
		assertNotFound(() -> adminShopService.getDetail(shopId));
		assertNotFound(() -> adminDesignService.getList(shopId));
		assertEquals(GlobalErrorCode.NOT_FOUND, assertThrows(CustomException.class,
			() -> imageUploadUrlService.issueForDesignByAdmin(shopId, List.of())).getErrorCode());
	}

	// 진행 중인 견적 요청과 견적서만 닫고, 이미 끝난 견적과 다른 샵의 견적은 그대로 두는지 확인한다.
	@Test
	void closesOnlyActiveEstimatesOfTheShop() {
		EstimateResponse pending = response(shop, EstimateResponseStatus.PENDING, TOMORROW);
		EstimateResponse proposed = response(shop, EstimateResponseStatus.PROPOSED, TOMORROW);
		EstimateResponse declined = response(shop, EstimateResponseStatus.DECLINED, TOMORROW);
		EstimateResponse expired = response(shop, EstimateResponseStatus.PENDING, TOMORROW.minusDays(2));
		EstimateResponse ofOtherShop = response(otherShop, EstimateResponseStatus.PENDING, TOMORROW);

		service.delete(owner.getId(), shop.getId());

		assertEquals(EstimateResponseStatus.AUTO_CLOSED, statusOf(pending));
		assertEquals(EstimateResponseStatus.AUTO_CLOSED, statusOf(proposed));
		assertEquals(EstimateResponseStatus.DECLINED, statusOf(declined));
		assertEquals(EstimateResponseStatus.PENDING, statusOf(expired));
		assertEquals(EstimateResponseStatus.PENDING, statusOf(ofOtherShop));
	}

	// 배너는 지우지 않고 삭제한 샵과의 연결만 끊어 이벤트 상세로 이동하게 하는지 확인한다.
	@Test
	void unlinksBannersOfTheShop() {
		Event banner = banner(shop);
		Event otherBanner = banner(otherShop);

		service.delete(owner.getId(), shop.getId());

		assertNull(reload(Event.class, banner.getId()).getShopId());
		assertEquals(otherShop.getId(), reload(Event.class, otherBanner.getId()).getShopId());
	}

	// 진행 중인 예약이 있으면 사장님도 관리자도 삭제할 수 없고, 아무것도 바뀌지 않는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class,
		names = {"REQUESTED", "DEPOSIT_PENDING", "DEPOSIT_CONFIRMED", "CHANGE_REQUESTED", "CONFIRMED", "CHANGED"})
	void refusesWithActiveReservation(ReservationStatus status) {
		reservation(shop, status);

		assertRefused(ShopErrorCode.ACTIVE_RESERVATION_EXISTS, () -> service.delete(owner.getId(), shop.getId()));
		assertRefused(ShopErrorCode.ACTIVE_RESERVATION_EXISTS, () -> service.deleteByAdmin(shop.getId()));

		assertNull(reload(Shop.class, shop.getId()).getDeletedAt());
	}

	// 끝난 예약이나 다른 샵의 예약은 삭제를 막지 않고, 끝난 예약 기록은 그대로 남는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ReservationStatus.class, names = {"REJECTED", "CANCELLED", "CANCELLED_UNPAID", "COMPLETED"})
	void deletesWithOnlyClosedReservations(ReservationStatus status) {
		Reservation closed = reservation(shop, status);
		reservation(otherShop, ReservationStatus.CONFIRMED);

		service.delete(owner.getId(), shop.getId());

		assertNotNull(reload(Shop.class, shop.getId()).getDeletedAt());
		assertEquals(status, reload(Reservation.class, closed.getId()).getStatus());
	}

	// 심사 상태와 관계없이 삭제할 수 있는지 확인한다.
	@ParameterizedTest
	@EnumSource(ShopApprovalStatus.class)
	void deletesInAnyApprovalStatus(ShopApprovalStatus status) {
		Shop target = shop(owner, status);

		service.delete(owner.getId(), target.getId());

		assertNotNull(reload(Shop.class, target.getId()).getDeletedAt());
	}

	// 소유자가 아닌 회원은 삭제할 수 없고, 관리자는 소유자가 아니어도 삭제할 수 있는지 확인한다.
	@Test
	void allowsOnlyOwnerOrAdmin() {
		assertRefused(ShopErrorCode.NOT_OWNER, () -> service.delete(customer.getId(), shop.getId()));

		service.deleteByAdmin(shop.getId());

		assertNotNull(reload(Shop.class, shop.getId()).getDeletedAt());
	}

	// 없는 샵이거나 이미 삭제한 샵이면 찾을 수 없다고 응답하는지 확인한다.
	@Test
	void refusesUnknownOrDeletedShop() {
		service.delete(owner.getId(), shop.getId());

		assertNotFound(() -> service.delete(owner.getId(), shop.getId()));
		assertNotFound(() -> service.deleteByAdmin(shop.getId()));
		assertNotFound(() -> service.deleteByAdmin(-1L));
	}

	private void assertNotFound(Executable action) {
		assertRefused(ShopErrorCode.NOT_FOUND, action);
	}

	private void assertRefused(ShopErrorCode errorCode, Executable action) {
		assertEquals(errorCode, assertThrows(CustomException.class, action).getErrorCode());
	}

	private EstimateResponseStatus statusOf(EstimateResponse response) {
		return reload(EstimateResponse.class, response.getId()).getStatus();
	}

	/** 샵에 디자인을 하나 등록하고, 고객이 샵과 디자인을 찜한다. */
	private Design like(Shop target) {
		Design design = persist(Design.builder().shop(target).designImageUrl("designs/a.jpg").build());
		persist(ShopLike.builder().user(customer).shop(target).build());
		persist(DesignLike.builder().user(customer).design(design).build());
		return design;
	}

	private Event banner(Shop target) {
		LocalDate today = LocalDate.now();
		return persist(Event.builder().title("오픈 이벤트").eventImageUrl("events/a.jpg").detailImageKeys(List.of())
			.startDate(today).endDate(today).displayOrder(1).visible(true).shop(target).build());
	}

	private Reservation reservation(Shop target, ReservationStatus status) {
		EstimateSchedule schedule = persist(EstimateSchedule.builder()
			.estimateResponse(response(target, EstimateResponseStatus.PROPOSED, TOMORROW))
			.designer(persist(Designer.builder().shop(target).name("서연").build()))
			.startsAt(TOMORROW).endsAt(TOMORROW.plusHours(2)).build());
		return persist(Reservation.builder().user(customer).estimateSchedule(schedule).status(status)
			.startsAt(TOMORROW).endsAt(TOMORROW.plusHours(2)).build());
	}

	private EstimateResponse response(Shop target, EstimateResponseStatus status, LocalDateTime expiresAt) {
		Estimate estimate = persist(Estimate.builder().user(customer).estimateImageUrl("estimates/1.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(List.of()).expiresAt(expiresAt).build());
		return persist(EstimateResponse.builder().estimate(estimate).shop(target).status(status).expiresAt(expiresAt)
			.build());
	}

	/** 공개 조회 조건(승인, 영업시간, 이미지)을 채운 샵을 저장한다. */
	private Shop shop(User shopOwner, ShopApprovalStatus status) {
		return persist(Shop.builder().user(shopOwner).shopName("손샘물").shopAddress("서울특별시 마포구 양화로 123")
			.latitude(new BigDecimal("37.5567300")).longitude(new BigDecimal("126.9239600"))
			.businessHour(Map.of(DayOfWeek.MONDAY, new DayHours(false, LocalTime.of(10, 0), LocalTime.of(20, 0))))
			.shopImage(List.of("shops/a.jpg")).status(ShopStatus.OPERATING).approvalStatus(status).build());
	}

	private User user() {
		return persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("user-" + UUID.randomUUID())
			.name("김민지").build());
	}

	private <T> T reload(Class<T> type, Long id) {
		return Objects.requireNonNull(transactionTemplate.execute(status -> entityManager.find(type, id)));
	}

	private <T> T persist(T entity) {
		transactionTemplate.executeWithoutResult(status -> entityManager.persist(entity));
		return entity;
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackages = "nailroad.domain")
	@EnableJpaRepositories(basePackageClasses = {ShopRepository.class, DesignRepository.class,
		EstimateResponseRepository.class, ReservationRepository.class, EventRepository.class,
		NotificationRepository.class, UserRepository.class})
	@Import({ShopDeletionService.class, OwnerShopService.class, DesignerService.class, ShopDesignService.class,
		ShopLikeService.class, MyLikeService.class, EstimateAnswerService.class, AdminShopService.class,
		AdminDesignService.class, ImageUploadUrlService.class, NotificationService.class,
		CloudFrontImageUrlService.class, ClockConfig.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
