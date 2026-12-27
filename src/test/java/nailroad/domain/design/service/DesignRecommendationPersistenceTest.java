package nailroad.domain.design.service;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.EntityManager;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.DesignRecommendationResponse;
import nailroad.domain.design.dto.DesignSearchResponse;
import nailroad.domain.design.dto.response.FilterItem;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignLike;
import nailroad.domain.design.entity.DesignFilter;
import nailroad.domain.design.entity.FilterOption;
import nailroad.domain.design.enums.FilterSource;
import nailroad.domain.design.enums.FilterType;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.design.repository.DesignSearchRepository;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.Shop.DayHours;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AccountType;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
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

@SpringJUnitConfig(DesignRecommendationPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true",
	"app.cloudfront.base-url=https://images.example.com"
})
class DesignRecommendationPersistenceTest {

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "design_recommendation_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
		// 추천 쿼리(네이티브 쿼리)는 default_schema를 따르지 않으므로, 커넥션의 search_path도 격리 스키마로 맞춘다.
		registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO " + schema);
	}

	@Autowired
	private DesignService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	private final FilterOption soft = option(FilterType.HASHTAG, "SOFT_NAIL", true);
	private final FilterOption knit = option(FilterType.HASHTAG, "KNIT_NAIL", true);
	private final FilterOption heart = option(FilterType.HASHTAG, "HEART_NAIL", true);
	private final FilterOption check = option(FilterType.HASHTAG, "CHECK_NAIL", true);
	private final FilterOption christmas = option(FilterType.HASHTAG, "CHRISTMAS_NAIL", false);
	private final FilterOption french = option(FilterType.STYLE, "FRENCH", true);
	private Shop publicShop;

	@BeforeEach
	void setUp() {
		List.of(soft, knit, heart, check, christmas, french).forEach(this::persist);
		publicShop = shop(ShopApprovalStatus.APPROVED);
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("DesignLike", "DesignFilter", "FilterOption", "Design", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 겹치는 해시태그가 많은 디자인부터, 같으면 최신 디자인부터 보여주고, 하나도 겹치지 않는 디자인은 빼는지 확인한다.
	@Test
	void ordersByMatchCountThenNewest() {
		User me = user(soft, knit, heart);
		Design oldestThree = design(publicShop, soft, knit, heart);
		Design olderTwo = design(publicShop, soft, knit, check);
		Design newerOne = design(publicShop, heart);
		Design newerTwo = design(publicShop, knit, heart);
		design(publicShop, check);

		// 결과 수와 size가 같으면 다음 페이지가 없어야 한다.
		DesignRecommendationResponse response = service.getRecommendations(me.getId(), null, "4");

		assertEquals(List.of(oldestThree.getId(), newerTwo.getId(), olderTwo.getId(), newerOne.getId()), ids(response));
		assertFalse(response.hasNext());
		assertNull(response.nextCursor());
	}

	// 노출이 꺼진 해시태그는 겹쳐도 세지 않고, 공개되지 않은 샵의 디자인과 삭제하거나 숨긴 디자인은 빼는지 확인한다.
	@Test
	void ignoresHiddenHashtagsNonPublicShopsAndDeletedDesigns() {
		User me = user(soft, knit, christmas);
		Design two = design(publicShop, soft, knit);
		Design oneAndHidden = design(publicShop, soft, christmas);
		design(publicShop, christmas);
		design(shop(ShopApprovalStatus.PENDING), soft, knit);
		Long deletedId = design(publicShop, soft, knit).getId();
		Long hiddenId = design(publicShop, soft, knit).getId();
		transactionTemplate.executeWithoutResult(status -> {
			entityManager.find(Design.class, deletedId).delete(LocalDateTime.now());
			entityManager.find(Design.class, hiddenId).changeVisibility(false);
		});

		DesignRecommendationResponse response = service.getRecommendations(me.getId(), null, "20");

		assertEquals(List.of(two.getId(), oneAndHidden.getId()), ids(response));
	}

	// 겹친 개수가 같은 디자인이 페이지 경계에 걸치거나 다음 페이지에서 겹친 개수가 줄어도, 빠지거나 겹치지 않고 이어지는지 확인한다.
	@Test
	void pagesByMatchCountAndId() {
		User me = user(soft, knit);
		Design first = design(publicShop, soft, knit);
		Design second = design(publicShop, soft, knit);
		Design third = design(publicShop, soft, knit);
		Design newestOne = design(publicShop, soft);

		DesignRecommendationResponse firstPage = service.getRecommendations(me.getId(), null, "2");
		DesignRecommendationResponse secondPage = service.getRecommendations(me.getId(), firstPage.nextCursor(), "2");

		assertEquals(List.of(third.getId(), second.getId()), ids(firstPage));
		assertTrue(firstPage.hasNext());
		assertEquals("2-" + second.getId(), firstPage.nextCursor());
		assertEquals(List.of(first.getId(), newestOne.getId()), ids(secondPage));
		assertFalse(secondPage.hasNext());
		assertNull(secondPage.nextCursor());
	}

	// 디자인 정보와 내가 찜한 디자인 여부를 함께 내려주는지 확인한다. 다른 사람의 찜은 반영하지 않는다.
	@Test
	void returnsDesignInfoWithMyLikes() {
		User me = user(soft);
		Design liked = design(publicShop, soft, french);
		Design likedByOther = design(publicShop, soft);
		like(me, liked);
		like(user(), likedByOther);

		List<DesignSearchResponse.Item> items = service.getRecommendations(me.getId(), null, "20").items();

		assertEquals(List.of(false, true), items.stream().map(DesignSearchResponse.Item::isLiked).toList());
		assertEquals(publicShop.getId(), items.getLast().shopId());
		assertEquals("https://images.example.com/designs/1.jpg", items.getLast().designImageUrl());
		assertEquals(List.of(new FilterItem("FRENCH", "FRENCH")), items.getLast().styles());
	}

	// 로그인하지 않았거나, 취향이 없거나, 겹치는 디자인이 없으면 오류 없이 빈 목록을 내려주는지 확인한다.
	@Test
	void returnsEmptyWithoutUserOrPreferencesOrMatches() {
		design(publicShop, soft);

		for (Long userId : List.of(user().getId(), user(check).getId())) {
			assertEmpty(service.getRecommendations(userId, null, "20"));
		}
		assertEmpty(service.getRecommendations(null, null, "20"));
	}

	// size가 1~50 밖이거나 cursor 형식이 잘못되면, 로그인하지 않았어도 잘못된 요청으로 거절하는지 확인한다.
	@ParameterizedTest
	@CsvSource(value = {
		"null, 0, INVALID_PAGE_SIZE", "null, 51, INVALID_PAGE_SIZE",
		"abc, 20, INVALID_CURSOR", "0-5, 20, INVALID_CURSOR", "2-0, 20, INVALID_CURSOR", "2, 20, INVALID_CURSOR",
		"2-5-1, 20, INVALID_CURSOR"
	}, nullValues = "null")
	void refusesInvalidPaging(String cursor, String size, DesignErrorCode expected) {
		User me = user(soft);

		for (Long userId : new Long[] {me.getId(), null}) {
			CustomException exception = assertThrows(CustomException.class,
				() -> service.getRecommendations(userId, cursor, size));
			assertEquals(expected, exception.getErrorCode());
		}
	}

	private void assertEmpty(DesignRecommendationResponse response) {
		assertEquals(List.of(), response.items());
		assertFalse(response.hasNext());
		assertNull(response.nextCursor());
	}

	private List<Long> ids(DesignRecommendationResponse response) {
		return response.items().stream().map(DesignSearchResponse.Item::designId).toList();
	}

	private void like(User user, Design design) {
		persist(DesignLike.builder().user(user).design(design).build());
	}

	private static FilterOption option(FilterType type, String code, boolean exposed) {
		return FilterOption.builder().filterType(type).code(code).label(code).exposed(exposed).sortOrder(1).build();
	}

	private Design design(Shop shop, FilterOption... options) {
		Design design = persist(Design.builder().shop(shop).name("봄 네일").designImageUrl("designs/1.jpg")
			.imageWidth(300).imageHeight(400).build());
		for (FilterOption option : options) {
			persist(DesignFilter.builder().design(design).filterOption(option).source(FilterSource.AI).build());
		}
		return design;
	}

	private Shop shop(ShopApprovalStatus status) {
		return persist(Shop.builder().user(user()).shopName("손샘물").shopAddress("서울특별시 서대문구 이대로 21")
			.approvalStatus(status).businessHour(Map.of(DayOfWeek.MONDAY, new DayHours(true, null, null)))
			.shopImage(List.of("shops/1.jpg")).build());
	}

	private User user(FilterOption... preferredTags) {
		User user = User.builder().authProvider(AuthProvider.KAKAO).providerUserId("user-" + UUID.randomUUID())
			.name("김민지").accountType(AccountType.CUSTOMER).build();
		if (preferredTags.length > 0) {
			user.changePreferredTagNames(Stream.of(preferredTags).map(FilterOption::getCode).toList());
		}
		return persist(user);
	}

	private <T> T persist(T entity) {
		return Objects.requireNonNull(transactionTemplate.execute(status -> {
			entityManager.persist(entity);
			return entity;
		}));
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackageClasses = {User.class, Shop.class, Design.class, Reservation.class, Estimate.class})
	@EnableJpaRepositories(basePackageClasses = {DesignRepository.class, ShopRepository.class, UserRepository.class})
	@Import({DesignService.class, DesignSearchRepository.class, CloudFrontImageUrlService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
