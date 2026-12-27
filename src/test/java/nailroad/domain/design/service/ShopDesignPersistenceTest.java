package nailroad.domain.design.service;

import jakarta.persistence.EntityManager;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.Item;
import nailroad.domain.admin.service.AdminDesignService;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.DesignSearchResponse;
import nailroad.domain.design.dto.response.ShopDesignResponse;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignLike;
import nailroad.domain.design.repository.DesignLikeRepository;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.design.repository.DesignSearchRepository;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.Shop.DayHours;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.code.BaseErrorCode;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringJUnitConfig(ShopDesignPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class ShopDesignPersistenceTest {

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "shop_design_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
		// 네이티브 쿼리(findPublicShop)는 default_schema를 따르지 않으므로, 커넥션의 search_path도 격리 스키마로 맞춘다.
		registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO " + schema);
	}

	@Autowired
	private ShopDesignService service;
	@Autowired
	private AdminDesignService adminDesignService;
	@Autowired
	private DesignService designService;
	@Autowired
	private DesignLikeService designLikeService;
	@Autowired
	private DesignRepository designs;
	@Autowired
	private DesignLikeRepository designLikes;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@MockitoBean
	private CloudFrontImageUrlService imageUrlService;

	private User owner;
	private Shop shop;
	private Design first;
	private Design second;
	private Design third;

	// 테스트마다 새 사장님과 샵을 만들어 서로 영향을 주지 않게 한다.
	@BeforeEach
	void setUp() {
		owner = user();
		shop = shop(owner);
		first = design(shop, 0);
		second = design(shop, 0);
		third = design(shop, 1);
	}

	// 순서가 같은 기존 디자인은 등록순으로, 새로 등록한 디자인은 그 뒤에 보여주고 다른 샵 디자인은 빼는지 확인한다.
	@Test
	void listsOwnDesignsInOrder() {
		design(shop(user()), 0);

		assertEquals(List.of(first.getId(), second.getId(), third.getId()), listedIds());
		assertEquals(1, designs.findMaxSortOrder(shop.getId()));
		assertEquals(0, designs.findMaxSortOrder(Long.MAX_VALUE));
	}

	// 보낸 순서대로 목록이 바뀌는지 확인한다.
	@Test
	void changesOrder() {
		service.changeOrder(owner.getId(), shop.getId(), List.of(third.getId(), first.getId(), second.getId()));

		assertEquals(List.of(third.getId(), first.getId(), second.getId()), listedIds());
	}

	// 디자인이 빠지거나 중복되거나 다른 샵 디자인이 섞이면 거부하고 순서를 그대로 두는지 확인한다.
	@Test
	void rejectsOrderThatDoesNotMatchDesigns() {
		Design others = design(shop(user()), 0);

		for (List<Long> ids : List.of(
			List.of(third.getId(), first.getId()),
			List.of(third.getId(), first.getId(), first.getId()),
			List.of(third.getId(), second.getId(), first.getId(), first.getId()),
			List.of(third.getId(), first.getId(), others.getId()))) {
			assertError(DesignErrorCode.INVALID_ORDER, () -> service.changeOrder(owner.getId(), shop.getId(), ids));
		}
		assertEquals(List.of(first.getId(), second.getId(), third.getId()), listedIds());
	}

	// 삭제한 디자인은 행을 남긴 채 목록·상세·좋아요·찜에서 빠지고, 남은 디자인만으로 순서를 바꿀 수 있는지 확인한다.
	@Test
	void hidesDeletedDesignButKeepsRow() {
		User customer = user();
		persist(DesignLike.builder().user(customer).design(first).build());
		persist(DesignLike.builder().user(customer).design(second).build());

		service.delete(owner.getId(), shop.getId(), first.getId());

		assertEquals(List.of(second.getId(), third.getId()), listedIds());
		Design kept = designs.findById(first.getId()).orElseThrow();
		assertNotNull(kept.getDeletedAt());
		assertEquals(first.getDesignImageUrl(), kept.getDesignImageUrl());
		assertError(DesignErrorCode.DESIGN_NOT_FOUND, () -> designService.getDetail(null, first.getId()));
		assertError(DesignErrorCode.DESIGN_NOT_FOUND,
			() -> designLikeService.like(customer.getId(), first.getId()));
		assertEquals(List.of(second.getId()), designLikes
			.findMyLikes(customer.getId(), Long.MAX_VALUE, PageRequest.ofSize(10))
			.map(like -> like.getDesign().getId()).getContent());
		assertEquals(1, designLikes.countMyLikes(customer.getId()));

		service.changeOrder(owner.getId(), shop.getId(), List.of(third.getId(), second.getId()));
		assertEquals(List.of(third.getId(), second.getId()), listedIds());
	}

	// 디자인을 모두 삭제하면 샵에 디자인이 없는 것으로 보는지 확인한다.
	@Test
	void treatsShopAsEmptyAfterDeletingAll() {
		assertTrue(designs.existsByShop_IdAndDeletedAtIsNull(shop.getId()));

		List.of(first, second, third)
			.forEach(design -> service.delete(owner.getId(), shop.getId(), design.getId()));

		assertFalse(designs.existsByShop_IdAndDeletedAtIsNull(shop.getId()));
		assertEquals(List.of(), listedIds());
	}

	// 관리자가 숨긴 디자인은 관리자와 사장님 목록에는 남고 상세·좋아요·찜에서 빠지며, 다시 공개하면 돌아오는지 확인한다.
	@Test
	void hidesDesignFromCustomersUntilShownAgain() {
		User customer = user();
		persist(DesignLike.builder().user(customer).design(first).build());

		adminDesignService.changeVisibility(shop.getId(), first.getId(), false);

		assertEquals(List.of(false, true, true),
			adminDesignService.getList(shop.getId()).designs().stream().map(Item::visible).toList());
		assertEquals(List.of(first.getId(), second.getId(), third.getId()), listedIds());
		assertError(DesignErrorCode.DESIGN_NOT_FOUND, () -> designService.getDetail(null, first.getId()));
		assertError(DesignErrorCode.DESIGN_NOT_FOUND,
			() -> designLikeService.like(customer.getId(), first.getId()));
		assertTrue(designLikes.findMyLikes(customer.getId(), Long.MAX_VALUE, PageRequest.ofSize(10)).isEmpty());
		assertEquals(0, designLikes.countMyLikes(customer.getId()));

		adminDesignService.changeVisibility(shop.getId(), first.getId(), true);
		assertEquals(1, designLikes.countMyLikes(customer.getId()));
	}

	// 관리자가 삭제한 디자인은 관리자와 사장님 목록에서 모두 빠지고, 다시 삭제할 수 없는지 확인한다.
	@Test
	void deletesDesignByAdmin() {
		adminDesignService.delete(shop.getId(), first.getId());

		assertEquals(2, adminDesignService.getList(shop.getId()).totalCount());
		assertEquals(List.of(second.getId(), third.getId()), listedIds());
		assertError(DesignErrorCode.DESIGN_NOT_FOUND, () -> adminDesignService.delete(shop.getId(), first.getId()));
	}

	// 샵이 없거나 다른 샵의 디자인이면 관리자 요청도 거부하는지 확인한다.
	@Test
	void rejectsAdminRequestsForMissingShopOrOtherShopsDesign() {
		Design others = design(shop(user()), 0);

		assertError(ShopErrorCode.NOT_FOUND, () -> adminDesignService.getList(Long.MAX_VALUE));
		assertError(ShopErrorCode.NOT_FOUND, () -> adminDesignService.delete(Long.MAX_VALUE, first.getId()));
		assertError(DesignErrorCode.DESIGN_NOT_FOUND, () -> adminDesignService.delete(shop.getId(), others.getId()));
	}

	// 이미 삭제했거나 다른 샵에 있는 디자인은 찾지 못한 것으로 처리하는지 확인한다.
	@Test
	void rejectsDeletingMissingDesign() {
		Design others = design(shop(user()), 0);
		service.delete(owner.getId(), shop.getId(), first.getId());

		assertError(DesignErrorCode.DESIGN_NOT_FOUND,
			() -> service.delete(owner.getId(), shop.getId(), first.getId()));
		assertError(DesignErrorCode.DESIGN_NOT_FOUND,
			() -> service.delete(owner.getId(), shop.getId(), others.getId()));
	}

	// 샵 소유자가 아니거나 샵이 없으면 세 기능을 모두 거부하는지 확인한다.
	@Test
	void rejectsNonOwnerAndMissingShop() {
		Long strangerId = user().getId();
		List<Long> ids = List.of(first.getId(), second.getId(), third.getId());

		assertError(DesignErrorCode.NOT_SHOP_OWNER, () -> service.getDesigns(strangerId, shop.getId()));
		assertError(DesignErrorCode.NOT_SHOP_OWNER, () -> service.delete(strangerId, shop.getId(), first.getId()));
		assertError(DesignErrorCode.NOT_SHOP_OWNER, () -> service.changeOrder(strangerId, shop.getId(), ids));
		assertError(ShopErrorCode.NOT_FOUND, () -> service.getDesigns(owner.getId(), Long.MAX_VALUE));
		assertError(ShopErrorCode.NOT_FOUND, () -> service.delete(owner.getId(), Long.MAX_VALUE, first.getId()));
		assertError(ShopErrorCode.NOT_FOUND, () -> service.changeOrder(owner.getId(), Long.MAX_VALUE, ids));
	}

	// 고객에게는 그 샵의 디자인만 사장님이 정한 순서대로 보여주고, 삭제하거나 숨긴 디자인은 빼는지 확인한다.
	@Test
	void listsVisibleDesignsToCustomersInOwnerOrder() {
		design(shop(user()), 0);
		Design hidden = design(shop, 2);
		Design deleted = design(shop, 3);
		service.changeOrder(owner.getId(), shop.getId(),
			List.of(third.getId(), hidden.getId(), first.getId(), deleted.getId(), second.getId()));
		adminDesignService.changeVisibility(shop.getId(), hidden.getId(), false);
		service.delete(owner.getId(), shop.getId(), deleted.getId());

		assertEquals(List.of(third.getId(), first.getId(), second.getId()),
			designService.getShopDesigns(null, shop.getId()).stream().map(DesignSearchResponse.Item::designId).toList());
	}

	// 고객용 목록에 내가 찜한 디자인만 표시하고, 로그인하지 않았으면 표시하지 않는지 확인한다.
	@Test
	void marksMyLikesInShopDesigns() {
		User customer = user();
		persist(DesignLike.builder().user(customer).design(second).build());
		persist(DesignLike.builder().user(user()).design(first).build());

		assertEquals(List.of(false, true, false), designService.getShopDesigns(customer.getId(), shop.getId()).stream()
			.map(DesignSearchResponse.Item::isLiked).toList());
		assertEquals(List.of(false, false, false), designService.getShopDesigns(null, shop.getId()).stream()
			.map(DesignSearchResponse.Item::isLiked).toList());
	}

	// 디자인이 없는 샵은 빈 목록을, 공개되지 않았거나 없는 샵은 샵 없음 오류를 내려주는지 확인한다.
	@Test
	void returnsEmptyOrNotFoundForShopDesigns() {
		Shop pending = shop(user(), ShopApprovalStatus.PENDING);
		design(pending, 0);

		assertEquals(List.of(), designService.getShopDesigns(null, shop(user()).getId()));
		assertError(ShopErrorCode.NOT_FOUND, () -> designService.getShopDesigns(null, pending.getId()));
		assertError(ShopErrorCode.NOT_FOUND, () -> designService.getShopDesigns(null, Long.MAX_VALUE));
	}

	private List<Long> listedIds() {
		return service.getDesigns(owner.getId(), shop.getId()).stream().map(ShopDesignResponse::designId).toList();
	}

	private static void assertError(BaseErrorCode expected, Executable call) {
		assertEquals(expected, assertThrows(CustomException.class, call).getErrorCode());
	}

	private User user() {
		return persist(User.builder().authProvider(AuthProvider.KAKAO)
			.providerUserId(UUID.randomUUID().toString()).build());
	}

	private Shop shop(User user) {
		return shop(user, ShopApprovalStatus.APPROVED);
	}

	private Shop shop(User user, ShopApprovalStatus approvalStatus) {
		return persist(Shop.builder().user(user).shopName("민서네일").shopAddress("서울특별시 마포구 양화로 123")
			.approvalStatus(approvalStatus).businessHour(Map.of(DayOfWeek.MONDAY, new DayHours(true, null, null)))
			.shopImage(List.of("shops/1.jpg")).build());
	}

	private Design design(Shop shop, int sortOrder) {
		return persist(Design.builder().shop(shop).name("핑크 시럽")
			.designImageUrl("designs/1/" + UUID.randomUUID() + ".jpg").imageWidth(300).imageHeight(400)
			.sortOrder(sortOrder).build());
	}

	private <T> T persist(T entity) {
		transactionTemplate.executeWithoutResult(status -> entityManager.persist(entity));
		return entity;
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	// 리뷰(ShopReview)가 예약을 참조하므로 예약과 견적 엔티티도 함께 등록한다.
	@EntityScan(basePackageClasses = {Shop.class, User.class, Reservation.class, Estimate.class, Design.class})
	@EnableJpaRepositories(basePackages = {"nailroad.domain.shop.repository", "nailroad.domain.design.repository",
		"nailroad.domain.user.repository"})
	@Import({ShopDesignService.class, AdminDesignService.class, DesignService.class, DesignLikeService.class,
		DesignSearchRepository.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
