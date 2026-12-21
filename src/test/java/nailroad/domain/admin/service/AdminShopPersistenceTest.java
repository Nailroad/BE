package nailroad.domain.admin.service;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.Detail;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.ListResponse;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AccountType;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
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
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringJUnitConfig(AdminShopPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class AdminShopPersistenceTest {

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "admin_shop_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private AdminShopService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 필터 없이 조회하면 모든 입점 신청을 최근 신청순으로, 카드에 필요한 정보와 함께 보여주는지 확인한다.
	@Test
	void listsAllApplicationsNewestFirst() {
		Shop pending = shop("오늘네일", ShopApprovalStatus.PENDING);
		Shop approved = shop("봄네일", ShopApprovalStatus.APPROVED);
		Shop rejected = shop("손샘물", ShopApprovalStatus.REJECTED);

		ListResponse response = service.getList(null);

		assertEquals(3, response.totalCount());
		assertEquals(List.of(rejected.getId(), approved.getId(), pending.getId()),
			response.shops().stream().map(Item::shopId).toList());
		assertEquals(new Item(pending.getId(), "오늘네일", "02-123-4567", "서울특별시 관악구 남부순환로 1800", "2층 201호",
			ShopApprovalStatus.PENDING), response.shops().getLast());
	}

	// 승인 상태로 거르면 그 상태의 신청만 보여주는지 확인한다.
	@Test
	void filtersByApprovalStatus() {
		Shop olderPending = shop("오늘네일", ShopApprovalStatus.PENDING);
		shop("봄네일", ShopApprovalStatus.APPROVED);
		Shop newerPending = shop("손샘물", ShopApprovalStatus.PENDING);

		ListResponse response = service.getList(ShopApprovalStatus.PENDING);

		assertEquals(2, response.totalCount());
		assertEquals(List.of(newerPending.getId(), olderPending.getId()),
			response.shops().stream().map(Item::shopId).toList());
	}

	// 상세는 사장님 연락처와 정산 계좌, 신청 시각까지 보여주는지 확인한다.
	@Test
	void getsApplicationDetail() {
		Shop shop = shop("오늘네일", ShopApprovalStatus.PENDING);

		Detail detail = service.getDetail(shop.getId());

		assertEquals(new Detail(shop.getId(), "오늘네일", "02-123-4567", "010-0000-1001",
			"서울특별시 관악구 남부순환로 1800", "2층 201호", "국민은행", "12345678901234", "김사장",
			ShopApprovalStatus.PENDING, null, reload(shop).getCreatedAt()), detail);
	}

	// 승인 대기 신청을 승인하면 승인 완료가 되는지 확인한다.
	@Test
	void approvesPendingApplication() {
		Shop shop = shop("오늘네일", ShopApprovalStatus.PENDING);

		service.approve(shop.getId());

		assertEquals(ShopApprovalStatus.APPROVED, reload(shop).getApprovalStatus());
	}

	// 승인 대기 신청을 반려하면 반려가 되고, 앞뒤 공백을 뺀 반려 사유가 상세에 보이는지 확인한다.
	@Test
	void rejectsPendingApplicationWithReason() {
		Shop shop = shop("오늘네일", ShopApprovalStatus.PENDING);

		service.reject(shop.getId(), "  사업자 정보를 확인할 수 없습니다.  ");

		assertEquals(ShopApprovalStatus.REJECTED, reload(shop).getApprovalStatus());
		assertEquals("사업자 정보를 확인할 수 없습니다.", service.getDetail(shop.getId()).rejectReason());
	}

	// 반려 사유는 선택이라, 없거나 비어 있으면 사유 없이 반려되는지 확인한다.
	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = "   ")
	void rejectsWithoutReason(String reason) {
		Shop shop = shop("오늘네일", ShopApprovalStatus.PENDING);

		service.reject(shop.getId(), reason);

		assertEquals(ShopApprovalStatus.REJECTED, reload(shop).getApprovalStatus());
		assertNull(reload(shop).getRejectReason());
	}

	// 승인 대기가 아닌 신청은 승인하거나 반려할 수 없고, 상태가 그대로인지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ShopApprovalStatus.class, names = "PENDING", mode = EnumSource.Mode.EXCLUDE)
	void refusesUnlessPending(ShopApprovalStatus status) {
		Shop shop = shop("오늘네일", status);

		assertRefused(shop, status, ShopErrorCode.NOT_PENDING, () -> service.approve(shop.getId()));
		assertRefused(shop, status, ShopErrorCode.NOT_PENDING, () -> service.reject(shop.getId(), "사유"));
	}

	// 없는 샵은 찾을 수 없다고 응답하는지 확인한다.
	@Test
	void refusesUnknownShop() {
		assertEquals(ShopErrorCode.NOT_FOUND,
			assertThrows(CustomException.class, () -> service.getDetail(1_000L)).getErrorCode());
		assertEquals(ShopErrorCode.NOT_FOUND,
			assertThrows(CustomException.class, () -> service.approve(1_000L)).getErrorCode());
		assertEquals(ShopErrorCode.NOT_FOUND,
			assertThrows(CustomException.class, () -> service.reject(1_000L, null)).getErrorCode());
	}

	private void assertRefused(Shop shop, ShopApprovalStatus unchangedStatus, ShopErrorCode errorCode,
		Executable action) {
		assertEquals(errorCode, assertThrows(CustomException.class, action).getErrorCode());
		assertEquals(unchangedStatus, reload(shop).getApprovalStatus());
	}

	private Shop shop(String name, ShopApprovalStatus status) {
		User owner = persist(User.builder().authProvider(AuthProvider.KAKAO)
			.providerUserId("owner-" + UUID.randomUUID()).name("사장님").accountType(AccountType.SHOP_OWNER).build());
		return persist(Shop.builder().user(owner).shopName(name).shopOwnerPhone("010-0000-1001")
			.shopPhone("02-123-4567").bankName("국민은행").accountNumber("12345678901234").accountHolder("김사장")
			.shopAddress("서울특별시 관악구 남부순환로 1800").detailAddress("2층 201호").approvalStatus(status).build());
	}

	private Shop reload(Shop shop) {
		return Objects.requireNonNull(
			transactionTemplate.execute(status -> entityManager.find(Shop.class, shop.getId())));
	}

	private <T> T persist(T entity) {
		transactionTemplate.executeWithoutResult(status -> entityManager.persist(entity));
		return entity;
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackageClasses = {Shop.class, User.class, Reservation.class, Estimate.class, Design.class})
	@EnableJpaRepositories(basePackageClasses = {ShopRepository.class, UserRepository.class})
	@Import({AdminShopService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
