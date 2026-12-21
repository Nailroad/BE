package nailroad.domain.user.service;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignLike;
import nailroad.domain.design.repository.DesignLikeRepository;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.ShopLike;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopLikeRepository;
import nailroad.domain.user.dto.MyLikeResponse.DesignItem;
import nailroad.domain.user.dto.MyLikeResponse.LikePage;
import nailroad.domain.user.dto.MyLikeResponse.ShopItem;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AccountType;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.code.GlobalErrorCode;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringJUnitConfig(MyLikePersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true",
	"app.cloudfront.base-url=https://images.example.com"
})
class MyLikePersistenceTest {

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "my_like_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private MyLikeService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	private User me;
	private Shop approvedShop;
	private Shop pendingShop;

	@BeforeEach
	void setUp() {
		me = user();
		approvedShop = shop("손샘물", ShopApprovalStatus.APPROVED, List.of("shops/1/front.jpg", "shops/1/inside.jpg"));
		pendingShop = shop("오늘네일", ShopApprovalStatus.PENDING, List.of("shops/2/front.jpg"));
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("DesignLike", "ShopLike", "Design", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 찜한 디자인을 최근에 찜한 순으로, 이미지 URL과 크기와 함께 보여주는지 확인한다.
	// 승인되지 않은 샵의 디자인, 다른 사람의 찜, 찜을 해제한 기록은 빼고 개수도 세지 않는다.
	@Test
	void listsMyDesignLikesNewestFirst() {
		Design older = design(approvedShop, "designs/1.jpg");
		Design newer = design(approvedShop, "designs/2.jpg");
		likeDesign(me, older, true);
		likeDesign(me, design(pendingShop, "designs/3.jpg"), true);
		likeDesign(me, design(approvedShop, "designs/4.jpg"), false);
		likeDesign(user(), design(approvedShop, "designs/5.jpg"), true);
		likeDesign(me, newer, true);

		LikePage<DesignItem> page = service.getDesignLikes(me.getId(), null, null);

		assertEquals(List.of(new DesignItem(newer.getId(), "https://images.example.com/designs/2.jpg", 300, 400),
			new DesignItem(older.getId(), "https://images.example.com/designs/1.jpg", 300, 400)), page.items());
		assertEquals(2, page.totalCount());
		assertFalse(page.hasNext());
		assertNull(page.nextCursor());
	}

	// 디자인 찜은 커서(마지막 찜 ID) 다음부터 size만큼 보여주고, 다음 페이지 여부와 커서를 알려주는지 확인한다.
	@Test
	void pagesDesignLikesByCursor() {
		// 찜하지 않은 디자인을 먼저 만들어, 디자인 ID와 찜 ID가 우연히 같아지지 않게 한다.
		design(approvedShop, "designs/0.jpg");
		Design first = design(approvedShop, "designs/1.jpg");
		Design second = design(approvedShop, "designs/2.jpg");
		Design third = design(approvedShop, "designs/3.jpg");
		likeDesign(me, first, true);
		DesignLike secondLike = likeDesign(me, second, true);
		likeDesign(me, third, true);

		LikePage<DesignItem> firstPage = service.getDesignLikes(me.getId(), null, 2);
		LikePage<DesignItem> secondPage = service.getDesignLikes(me.getId(), firstPage.nextCursor(), 2);

		assertEquals(List.of(third.getId(), second.getId()),
			firstPage.items().stream().map(DesignItem::designId).toList());
		assertTrue(firstPage.hasNext());
		assertEquals(secondLike.getId(), firstPage.nextCursor());
		assertEquals(List.of(first.getId()), secondPage.items().stream().map(DesignItem::designId).toList());
		assertFalse(secondPage.hasNext());
		assertEquals(3, secondPage.totalCount());
	}

	// 찜한 네일샵을 최근에 찜한 순으로, 대표 이미지(첫 번째 이미지)와 주소와 함께 보여주는지 확인한다.
	// 승인되지 않은 샵과 다른 사람의 찜은 빼고 개수도 세지 않는다.
	@Test
	void listsMyShopLikesNewestFirst() {
		Shop noImageShop = shop("봄네일", ShopApprovalStatus.APPROVED, List.of());
		likeShop(me, approvedShop);
		likeShop(me, pendingShop);
		likeShop(user(), noImageShop);
		likeShop(me, noImageShop);

		LikePage<ShopItem> page = service.getShopLikes(me.getId(), null, null);

		assertEquals(List.of(new ShopItem(noImageShop.getId(), "봄네일", null, "서울특별시 서대문구 이대로 21"),
			new ShopItem(approvedShop.getId(), "손샘물", "https://images.example.com/shops/1/front.jpg",
				"서울특별시 서대문구 이대로 21")), page.items());
		assertEquals(2, page.totalCount());
	}

	// 네일샵 찜도 커서와 size로 페이지를 나누는지 확인한다.
	@Test
	void pagesShopLikesByCursor() {
		Shop second = shop("봄네일", ShopApprovalStatus.APPROVED, List.of());
		likeShop(me, approvedShop);
		ShopLike secondLike = likeShop(me, second);

		LikePage<ShopItem> firstPage = service.getShopLikes(me.getId(), null, 1);
		LikePage<ShopItem> secondPage = service.getShopLikes(me.getId(), firstPage.nextCursor(), 1);

		assertEquals(second.getId(), firstPage.items().getFirst().shopId());
		assertTrue(firstPage.hasNext());
		assertEquals(secondLike.getId(), firstPage.nextCursor());
		assertEquals(approvedShop.getId(), secondPage.items().getFirst().shopId());
		assertFalse(secondPage.hasNext());
	}

	// size가 1~100 밖이거나 커서가 1보다 작으면 잘못된 요청으로 거절하는지 확인한다.
	@ParameterizedTest
	@CsvSource(value = {"null, 0", "null, 101", "0, 20"}, nullValues = "null")
	void refusesInvalidPaging(Long cursor, Integer size) {
		assertEquals(GlobalErrorCode.BAD_REQUEST,
			assertThrows(CustomException.class, () -> service.getDesignLikes(me.getId(), cursor, size)).getErrorCode());
		assertEquals(GlobalErrorCode.BAD_REQUEST,
			assertThrows(CustomException.class, () -> service.getShopLikes(me.getId(), cursor, size)).getErrorCode());
	}

	private DesignLike likeDesign(User user, Design design, boolean liked) {
		return persist(DesignLike.builder().user(user).design(design).liked(liked).build());
	}

	private ShopLike likeShop(User user, Shop shop) {
		return persist(ShopLike.builder().user(user).shop(shop).build());
	}

	private Design design(Shop shop, String imageKey) {
		return persist(Design.builder().shop(shop).name("봄 네일").designImageUrl(imageKey).imageWidth(300)
			.imageHeight(400).build());
	}

	private Shop shop(String name, ShopApprovalStatus status, List<String> imageKeys) {
		return persist(Shop.builder().user(user()).shopName(name).shopAddress("서울특별시 서대문구 이대로 21")
			.shopImage(imageKeys).approvalStatus(status).build());
	}

	private User user() {
		return persist(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("user-" + UUID.randomUUID())
			.name("김민지").accountType(AccountType.CUSTOMER).build());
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
	@EnableJpaRepositories(basePackageClasses = {DesignLikeRepository.class, ShopLikeRepository.class})
	@Import({MyLikeService.class, CloudFrontImageUrlService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
