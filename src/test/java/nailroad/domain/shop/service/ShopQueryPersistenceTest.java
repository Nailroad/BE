package nailroad.domain.shop.service;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.dto.request.ShopQueryRequest;
import nailroad.domain.shop.dto.request.ShopQueryRequest.Sort;
import nailroad.domain.shop.dto.response.ShopQueryResponse.ListResponse;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.Shop.DayHours;
import nailroad.domain.shop.entity.ShopLike;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.enums.ShopStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.config.JpaAuditingConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringJUnitConfig(ShopQueryPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class ShopQueryPersistenceTest {

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "shop_query_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
		// 샵 조회(네이티브 쿼리)는 default_schema를 따르지 않으므로, 커넥션의 search_path도 격리 스키마로 맞춘다.
		registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO " + schema);
	}

	@Autowired
	private ShopQueryService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	private User owner;

	@BeforeEach
	void setUp() {
		owner = user("owner");
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("ShopLike", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 영업 상태를 고르면 어떤 정렬이든 그 상태의 샵만 조회하고, 고르지 않으면 모두 조회하는지 확인한다.
	@ParameterizedTest
	@EnumSource(Sort.class)
	void filtersMapShopsByStatus(Sort sort) {
		Long operating = shop(ShopStatus.OPERATING);
		Long paused = shop(ShopStatus.PAUSED);

		assertEquals(List.of(operating), ids(service.getList(null, mapRequest(ShopStatus.OPERATING, null, sort))));
		assertEquals(List.of(paused), ids(service.getList(null, mapRequest(ShopStatus.PAUSED, null, sort))));
		assertEquals(List.of(paused, operating), ids(service.getList(null, mapRequest(null, null, sort))));
	}

	// 지도 범위 없이 검색할 때도 영업 상태로 거르는지 확인한다.
	@Test
	void filtersSearchedShopsByStatus() {
		Long operating = shop(ShopStatus.OPERATING);
		Long paused = shop(ShopStatus.PAUSED);

		assertEquals(List.of(operating), ids(service.getList(null, searchRequest(ShopStatus.OPERATING))));
		assertEquals(List.of(paused, operating), ids(service.getList(null, searchRequest(null))));
	}

	// 휴무중인 샵이 섞여 있어도 영업중인 샵으로 페이지를 채우고, 다음 페이지까지 빠짐없이 조회하는지 확인한다.
	@ParameterizedTest
	@EnumSource(Sort.class)
	void fillsPagesWithFilteredShops(Sort sort) {
		List<Long> expected = new ArrayList<>();
		for (int index = 0; index < 3; index++) {
			expected.addFirst(shop(ShopStatus.OPERATING));
			shop(ShopStatus.PAUSED);
		}

		ListResponse first = service.getList(null, mapRequest(ShopStatus.OPERATING, null, sort));
		ListResponse second = service.getList(null, mapRequest(ShopStatus.OPERATING, first.nextCursor(), sort));

		assertEquals(expected.subList(0, 2), ids(first));
		assertEquals(expected.subList(2, 3), ids(second));
	}

	// 샵 상세의 찜 수가 그 샵을 찜한 회원 수와 같은지 확인한다.
	@Test
	void countsLikesInDetail() {
		Long liked = shop(ShopStatus.OPERATING);
		Long unliked = shop(ShopStatus.OPERATING);
		like(user("customer"), liked);
		like(user("another"), liked);

		assertEquals(2, service.getDetail(null, liked).likeCount());
		assertEquals(0, service.getDetail(null, unliked).likeCount());
	}

	private List<Long> ids(ListResponse list) {
		return list.items().stream().map(ListResponse.Item::shopId).toList();
	}

	private ShopQueryRequest mapRequest(ShopStatus status, Long cursor, Sort sort) {
		return new ShopQueryRequest(null, status, cursor, 2, new BigDecimal("37.5"), new BigDecimal("37.6"),
			new BigDecimal("126.9"), new BigDecimal("127.0"), sort);
	}

	private ShopQueryRequest searchRequest(ShopStatus status) {
		return new ShopQueryRequest("네일", status, null, null, null, null, null, null, null);
	}

	private User user(String providerId) {
		return transactionTemplate.execute(tx -> {
			User user = User.builder().authProvider(AuthProvider.KAKAO).providerUserId(providerId).build();
			entityManager.persist(user);
			return user;
		});
	}

	private Long shop(ShopStatus status) {
		return transactionTemplate.execute(tx -> {
			Shop shop = Shop.builder().user(owner).shopName("오늘네일").shopAddress("서울특별시 서대문구 이대로 21")
				.latitude(new BigDecimal("37.55")).longitude(new BigDecimal("126.95"))
				.businessHour(Map.of(DayOfWeek.MONDAY, new DayHours(false, LocalTime.of(11, 0), LocalTime.of(22, 0))))
				.approvalStatus(ShopApprovalStatus.APPROVED).shopImage(List.of("shops/a.jpg")).status(status).build();
			entityManager.persist(shop);
			return shop.getId();
		});
	}

	private void like(User user, Long shopId) {
		transactionTemplate.executeWithoutResult(tx -> entityManager.persist(ShopLike.builder().user(user)
			.shop(entityManager.find(Shop.class, shopId)).build()));
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	// 리뷰(ShopReview)가 예약을 참조하므로 예약과 견적, 디자인 엔티티도 함께 등록한다.
	@EntityScan(basePackageClasses = {Shop.class, User.class, Reservation.class, Estimate.class, Design.class})
	@EnableJpaRepositories(basePackageClasses = ShopRepository.class)
	@Import({ShopQueryService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {

		@Bean
		CloudFrontImageUrlService cloudFrontImageUrlService() {
			return new CloudFrontImageUrlService("https://cdn.nailroad.test");
		}
	}
}
