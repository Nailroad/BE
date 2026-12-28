package nailroad.domain.shop.service;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.dto.request.ShopRegistrationRequest;
import nailroad.domain.shop.dto.request.ShopUpdateRequest;
import nailroad.domain.shop.dto.response.ShopRegistrationResponse;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.Shop.ShopEvent;
import nailroad.domain.shop.entity.ShopPrice;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.enums.ShopEventDiscountType;
import nailroad.domain.shop.enums.ShopStatus;
import nailroad.domain.shop.integration.AddressClient;
import nailroad.domain.shop.repository.ShopPriceRepository;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.JpaAuditingConfig;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(ShopRegistrationPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class ShopRegistrationPersistenceTest {

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "shop_registration_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private ShopService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@Autowired
	private ShopRepository shops;
	@Autowired
	private ShopPriceRepository prices;
	@MockitoBean
	private AddressClient coordinateClient;

	private final ShopRegistrationRequest request = new ShopRegistrationRequest(
		"민서네일", "010-0000-0000", "02-123-4567", "국민은행", "12345678901234", "김민서", "서울특별시 마포구 양화로 123",
		"2층");

	@AfterEach
	void cleanUp() {
		prices.deleteAll();
		shops.deleteAll();
		transactionTemplate.executeWithoutResult(status -> entityManager.createQuery("delete from User").executeUpdate());
	}

	// 실제 DB에 신청자·기본정보·초기 심사 상태가 저장되고 ID가 발급되는지 확인한다.
	@Test
	void persistsNewApplication() {
		User user = user("owner");

		ShopRegistrationResponse response = service.register(user.getId(), request);

		Shop saved = shops.findById(response.shopId()).orElseThrow();
		assertEquals(user.getId(), saved.getUser().getId());
		assertEquals(request.shopName(), saved.getShopName());
		assertEquals(request.shopOwnerPhone(), saved.getShopOwnerPhone());
		assertEquals(request.shopPhone(), saved.getShopPhone());
		assertEquals(request.bankName(), saved.getBankName());
		assertEquals(request.accountNumber(), saved.getAccountNumber());
		assertEquals(request.accountHolder(), saved.getAccountHolder());
		assertEquals(request.shopAddress(), saved.getShopAddress());
		assertEquals(request.detailAddress(), saved.getDetailAddress());
		assertEquals(ShopApprovalStatus.PENDING, saved.getApprovalStatus());
		assertEquals(ShopStatus.PAUSED, saved.getStatus());
	}

	// 중복 조회가 계정·샵 이름·기본주소와 심사 상태 조건을 정확히 적용하는지 확인한다.
	@ParameterizedTest
	@CsvSource({"PENDING,true", "APPROVED,true", "REJECTED,false", "NEEDS_REVISION,false"})
	void queriesDuplicateByApplicantAndShop(ShopApprovalStatus status, boolean expected) {
		User user = user("owner");
		User another = user("another");
		shops.saveAndFlush(Shop.builder().user(user)
			.shopName(request.shopName()).shopAddress(request.shopAddress()).approvalStatus(status).build());
		Set<ShopApprovalStatus> blocking = Set.of(ShopApprovalStatus.PENDING, ShopApprovalStatus.APPROVED);

		assertEquals(expected, shops.existsByUser_IdAndShopNameAndShopAddressAndApprovalStatusInAndDeletedAtIsNull(
			user.getId(), request.shopName(), request.shopAddress(), blocking));
		assertFalse(shops.existsByUser_IdAndShopNameAndShopAddressAndApprovalStatusInAndDeletedAtIsNull(
			another.getId(), request.shopName(), request.shopAddress(), blocking));
		assertFalse(shops.existsByUser_IdAndShopNameAndShopAddressAndApprovalStatusInAndDeletedAtIsNull(
			user.getId(), "다른 샵", request.shopAddress(), blocking));
		assertFalse(shops.existsByUser_IdAndShopNameAndShopAddressAndApprovalStatusInAndDeletedAtIsNull(
			user.getId(), request.shopName(), "다른 기본주소", blocking));
	}

	// 샵을 삭제하면 같은 이름과 주소로 다시 신청할 수 있는지 확인한다.
	@Test
	void allowsRegistrationAgainAfterDeletion() {
		User user = user("owner");
		Long deletedId = service.register(user.getId(), request).shopId();
		transactionTemplate.executeWithoutResult(status ->
			entityManager.find(Shop.class, deletedId).delete(LocalDateTime.now()));

		service.register(user.getId(), request);

		assertEquals(2, shops.count());
	}

	// 주소 좌표를 조회하는 사이에 회원이 탈퇴하면 샵을 저장하지 않고 인증 오류를 반환하는지 확인한다.
	@Test
	void rejectsRegistrationWhenUserWithdrawsDuringAddressLookup() {
		User user = user("owner");
		when(coordinateClient.lookup(request.shopAddress())).thenAnswer(invocation -> {
			transactionTemplate.executeWithoutResult(status ->
				entityManager.find(User.class, user.getId()).withdraw(LocalDateTime.now()));
			return Optional.empty();
		});

		AuthException exception = assertThrows(AuthException.class, () -> service.register(user.getId(), request));

		assertEquals(AuthErrorCode.USER_NOT_FOUND, exception.getErrorCode());
		assertEquals(0, shops.count());
	}

	// 이벤트가 jsonb로 저장·조회되고, 가격 정보를 다시 보내면 기존 가격이 요청 내용으로 교체되는지 확인한다.
	@Test
	void persistsEventsAndReplacesPrices() {
		User user = user("owner");
		Shop shop = shops.saveAndFlush(Shop.builder().user(user).shopName(request.shopName())
			.approvalStatus(ShopApprovalStatus.APPROVED).status(ShopStatus.PAUSED).build());
		List<ShopEvent> events = List.of(new ShopEvent("첫방문 할인", ShopEventDiscountType.PERCENT, 10, "중복 불가"));

		service.update(user.getId(), shop.getId(), new ShopUpdateRequest(null, null, null, null, null,
			"편안한 매장입니다.", events, List.of(new ShopUpdateRequest.Price("기본 젤네일", 68000))));
		service.update(user.getId(), shop.getId(), new ShopUpdateRequest(null, null, null, null, null,
			null, null, List.of(new ShopUpdateRequest.Price("자석젤", 78000), new ShopUpdateRequest.Price("원컬러", 55000))));

		Shop saved = shops.findById(shop.getId()).orElseThrow();
		assertEquals("편안한 매장입니다.", saved.getIntroduction());
		assertEquals(events, saved.getEvents());
		assertEquals(List.of("자석젤", "원컬러"), prices.findAllByShop_IdOrderByIdAsc(shop.getId()).stream()
			.map(ShopPrice::getServiceName).toList());
	}

	private User user(String providerId) {
		return transactionTemplate.execute(status -> {
			User user = User.builder().authProvider(AuthProvider.KAKAO).providerUserId(providerId).build();
			entityManager.persist(user);
			return user;
		});
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	// 리뷰(ShopReview)가 예약을 참조하므로 예약과 견적, 디자인 엔티티도 함께 등록한다.
	@EntityScan(basePackageClasses = {Shop.class, User.class, Reservation.class, Estimate.class, Design.class})
	@EnableJpaRepositories(basePackageClasses = {ShopRepository.class, UserRepository.class})
	@Import({ShopService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
