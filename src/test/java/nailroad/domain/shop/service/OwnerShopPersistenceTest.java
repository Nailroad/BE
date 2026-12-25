package nailroad.domain.shop.service;

import jakarta.persistence.EntityManager;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.dto.response.DesignerResponse;
import nailroad.domain.shop.dto.response.OwnerShopResponse;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.Shop.DayHours;
import nailroad.domain.shop.entity.ShopPrice;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AccountType;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.JpaAuditingConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@SpringJUnitConfig(OwnerShopPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true",
	"app.cloudfront.base-url=https://images.example.com"
})
class OwnerShopPersistenceTest {

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "owner_shop_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private OwnerShopService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	private User owner;

	@BeforeEach
	void setUp() {
		owner = user();
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("Design", "Designer", "ShopPrice", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 등록한 샵이 없으면 다른 사장님의 샵이 있어도 null을 돌려주는지 확인한다.
	@Test
	void returnsNullWithoutShop() {
		shop(user(), ShopApprovalStatus.APPROVED);

		assertNull(service.getMyShop(owner.getId()));
	}

	// 심사 중인 샵은 신청 정보와 함께, 아직 등록한 단계가 없다고 보여주는지 확인한다.
	@Test
	void returnsApplicationInfo() {
		Shop shop = shop(owner, ShopApprovalStatus.PENDING);

		assertEquals(new OwnerShopResponse(shop.getId(), "오늘네일", ShopApprovalStatus.PENDING, null,
			"02-123-4567", "010-0000-1001", "서울특별시 관악구 남부순환로 1800", "2층 201호", "국민은행",
			"12345678901234", "김사장", 0, List.of(), List.of()),
			service.getMyShop(owner.getId()));
	}

	// 샵 사진을 저장된 순서대로, 수정할 때 다시 보낼 키와 조회 URL을 함께 내려주는지 확인한다.
	@Test
	void returnsImagesInSavedOrder() {
		Shop shop = shop(owner, ShopApprovalStatus.APPROVED);
		transactionTemplate.executeWithoutResult(status -> entityManager.find(Shop.class, shop.getId())
			.updateBasicInfo(null, null, null, null, List.of("shops/1/b.jpg", "shops/1/a.jpg"), null, null));

		assertEquals(List.of(
				new OwnerShopResponse.Image("shops/1/b.jpg", "https://images.example.com/shops/1/b.jpg"),
				new OwnerShopResponse.Image("shops/1/a.jpg", "https://images.example.com/shops/1/a.jpg")),
			service.getMyShop(owner.getId()).images());
	}

	// 내 샵의 디자이너만 등록순으로 보여주는지 확인한다.
	@Test
	void returnsDesignersInRegistrationOrder() {
		Shop shop = shop(owner, ShopApprovalStatus.APPROVED);
		Designer first = persist(Designer.builder().shop(shop).name("수연").profileImageUrl("https://images.example.com/a.jpg")
			.description("아트 전문").specialties(List.of("아트", "젤")).build());
		Designer second = persist(Designer.builder().shop(shop).name("민지").build());
		persist(Designer.builder().shop(shop(user(), ShopApprovalStatus.APPROVED)).name("다른 샵").build());

		assertEquals(List.of(
				new DesignerResponse(first.getId(), "수연", "https://images.example.com/a.jpg", "아트 전문",
					List.of("아트", "젤")),
				new DesignerResponse(second.getId(), "민지", null, null, List.of())),
			service.getMyShop(owner.getId()).designers());
	}

	// 반려 후 다시 신청했으면 가장 최근에 신청한 샵을 보여주는지 확인한다.
	@Test
	void returnsLatestApplication() {
		shop(owner, ShopApprovalStatus.REJECTED);
		Shop latest = shop(owner, ShopApprovalStatus.PENDING);

		assertEquals(latest.getId(), service.getMyShop(owner.getId()).shopId());
	}

	// 반려된 샵은 반려 사유를 함께 보여주는지 확인한다.
	@Test
	void returnsRejectReason() {
		Shop shop = shop(owner, ShopApprovalStatus.PENDING);
		transactionTemplate.executeWithoutResult(status ->
			entityManager.find(Shop.class, shop.getId()).reject("사업자 정보를 확인할 수 없습니다."));

		OwnerShopResponse response = service.getMyShop(owner.getId());

		assertEquals(ShopApprovalStatus.REJECTED, response.approvalStatus());
		assertEquals("사업자 정보를 확인할 수 없습니다.", response.rejectReason());
	}

	// 등록 단계는 기본 정보, 가격, 디자인, 디자이너 순서이고, 앞에서부터 연속으로 끝낸 단계 수만 세는지 확인한다.
	@ParameterizedTest
	@CsvSource({
		"false, false, false, false, 0",
		"true, false, false, false, 1",
		"true, true, false, false, 2",
		"true, true, true, false, 3",
		"true, true, true, true, 4",
		"false, true, true, true, 0",
		"true, false, true, true, 1",
		"true, true, false, true, 2"
	})
	void countsStepsCompletedInOrder(boolean hours, boolean price, boolean design, boolean designer, int expected) {
		Shop shop = shop(owner, ShopApprovalStatus.APPROVED);
		if (hours) {
			setBusinessHours(shop);
		}
		if (price) {
			price(shop);
		}
		if (design) {
			design(shop);
		}
		if (designer) {
			persist(Designer.builder().shop(shop).name("수연").build());
		}

		assertEquals(expected, service.getMyShop(owner.getId()).completedSteps());
	}

	private void price(Shop shop) {
		persist(ShopPrice.builder().shop(shop).serviceName("기본 젤네일").servicePrice(50_000).build());
	}

	private void design(Shop shop) {
		persist(Design.builder().shop(shop).name("봄 네일").build());
	}

	private void setBusinessHours(Shop shop) {
		transactionTemplate.executeWithoutResult(status -> entityManager.find(Shop.class, shop.getId())
			.updateBasicInfo(null, Map.of(DayOfWeek.MONDAY, new DayHours(false, LocalTime.of(10, 0),
				LocalTime.of(20, 0))), null, null, null, null, null));
	}

	private User user() {
		return persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("owner-" + UUID.randomUUID())
			.name("사장님").accountType(AccountType.SHOP_OWNER).build());
	}

	private Shop shop(User shopOwner, ShopApprovalStatus status) {
		return persist(Shop.builder().user(shopOwner).shopName("오늘네일").shopOwnerPhone("010-0000-1001")
			.shopPhone("02-123-4567").bankName("국민은행").accountNumber("12345678901234").accountHolder("김사장")
			.shopAddress("서울특별시 관악구 남부순환로 1800").detailAddress("2층 201호").approvalStatus(status).build());
	}

	private <T> T persist(T entity) {
		transactionTemplate.executeWithoutResult(status -> entityManager.persist(entity));
		return entity;
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackageClasses = {Shop.class, User.class, Reservation.class, Estimate.class, Design.class})
	@EnableJpaRepositories(basePackageClasses = {ShopRepository.class, DesignRepository.class, UserRepository.class})
	@Import({OwnerShopService.class, CloudFrontImageUrlService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
