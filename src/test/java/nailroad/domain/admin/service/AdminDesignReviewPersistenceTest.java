package nailroad.domain.admin.service;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import nailroad.domain.admin.dto.request.DesignReviewRequest;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.ReviewItem;
import nailroad.domain.admin.dto.response.AdminDesignQueryResponse.ReviewListResponse;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.response.FilterItem;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignFilter;
import nailroad.domain.design.entity.FilterOption;
import nailroad.domain.design.enums.FilterSource;
import nailroad.domain.design.enums.FilterType;
import nailroad.domain.design.repository.DesignFilterRepository;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.code.BaseErrorCode;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringJUnitConfig(AdminDesignReviewPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class AdminDesignReviewPersistenceTest {

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "admin_design_review_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private AdminDesignService service;
	@Autowired
	private DesignFilterRepository designFilters;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@MockitoBean
	private CloudFrontImageUrlService imageUrlService;

	private final FilterOption syrup = option(FilterType.STYLE, "SYRUP", true);
	private final FilterOption french = option(FilterType.STYLE, "FRENCH", true);
	private final FilterOption oval = option(FilterType.SHAPE, "OVAL", true);
	private final FilterOption pink = option(FilterType.COLOR, "PINK", true);
	private final FilterOption knit = option(FilterType.HASHTAG, "KNIT_NAIL", true);
	private final FilterOption heart = option(FilterType.HASHTAG, "HEART_NAIL", true);
	private final FilterOption christmas = option(FilterType.HASHTAG, "CHRISTMAS_NAIL", false);
	private Shop shop;

	@BeforeEach
	void setUp() {
		List.of(syrup, french, oval, pink, knit, heart, christmas).forEach(this::persist);
		User owner = persist(User.builder().authProvider(AuthProvider.KAKAO)
			.providerUserId(UUID.randomUUID().toString()).build());
		shop = persist(Shop.builder().user(owner).shopName("오늘네일").shopAddress("서울특별시 관악구 남부순환로 1800")
			.approvalStatus(ShopApprovalStatus.APPROVED).build());
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status ->
			List.of("DesignFilter", "FilterOption", "Design", "Shop", "User")
				.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 검수 대기와 완료를 나눠 최신순으로 이어 보여주고, 두 탭의 개수는 숨긴 디자인을 포함하고 삭제한 디자인은 빼는지 확인한다.
	@Test
	void separatesPendingAndReviewedDesigns() {
		Design older = design();
		Design hidden = design();
		change(hidden, found -> found.changeVisibility(false));
		Design reviewed = design();
		change(reviewed, found -> found.completeReview(LocalDateTime.now(), List.of()));
		change(design(), found -> found.delete(LocalDateTime.now()));

		ReviewListResponse first = service.getReviewList(false, null, 1);
		ReviewListResponse second = service.getReviewList(false, first.nextCursor(), 1);

		assertEquals(List.of(hidden.getId()), ids(first));
		assertTrue(first.hasNext());
		assertEquals(2, first.pendingCount());
		assertEquals(1, first.reviewedCount());
		assertEquals(List.of(older.getId()), ids(second));
		assertFalse(second.hasNext());
		assertNull(second.nextCursor());
		assertEquals(List.of(reviewed.getId()), ids(service.getReviewList(true, null, null)));
	}

	// 샵 이름과 종류별 태그를 보여주고, 저장할 때 빠지지 않도록 노출이 꺼진 태그도 함께 보여주는지 확인한다.
	@Test
	void showsShopNameAndAllTags() {
		design(christmas, knit, pink, oval, syrup);

		ReviewItem item = service.getReviewList(false, null, null).items().getFirst();

		assertEquals("오늘네일", item.shopName());
		assertEquals(List.of("SYRUP"), codes(item.styles()));
		assertEquals(List.of("OVAL"), codes(item.shapes()));
		assertEquals(List.of("PINK"), codes(item.colors()));
		assertEquals(List.of("KNIT_NAIL", "CHRISTMAS_NAIL"), codes(item.hashtags()));
	}

	// 보낸 태그로 바꾸고 검수 완료로 처리하며, 그대로 둔 태그는 AI, 새로 붙인 태그는 ADMIN으로 남는지 확인한다.
	@Test
	void replacesTagsAndCompletesReview() {
		Design design = design(syrup, oval, pink, knit, christmas);

		service.review(design.getId(), new DesignReviewRequest(List.of("FRENCH"), List.of("OVAL"), List.of("PINK"),
			List.of("HEART_NAIL", "CHRISTMAS_NAIL", "HEART_NAIL")));

		assertEquals(Map.of("FRENCH", FilterSource.ADMIN, "OVAL", FilterSource.AI, "PINK", FilterSource.AI,
			"HEART_NAIL", FilterSource.ADMIN, "CHRISTMAS_NAIL", FilterSource.AI), sources(design));
		assertEquals(List.of(design.getId()), ids(service.getReviewList(true, null, null)));
	}

	// 첫 검수 때 AI가 붙인 태그만 원래 결과로 저장하고, 다시 고쳐도 처음 값을 유지하는지 확인한다.
	@Test
	void keepsOriginalAiTagsFromFirstReview() {
		Design design = design(syrup, oval, pink);
		persist(DesignFilter.builder().design(design).filterOption(knit).source(FilterSource.ADMIN).build());

		service.review(design.getId(),
			new DesignReviewRequest(List.of("FRENCH"), List.of("OVAL"), List.of("PINK"), List.of("KNIT_NAIL")));
		service.review(design.getId(),
			new DesignReviewRequest(List.of("FRENCH"), List.of("OVAL"), List.of("PINK"), List.of("HEART_NAIL")));

		change(design, found -> assertEquals(Set.of("STYLE:SYRUP", "SHAPE:OVAL", "COLOR:PINK"),
			Set.copyOf(found.getAiFilters())));
	}

	// 없는 코드, 다른 종류의 코드, 붙어 있지 않던 노출 꺼진 코드는 거부하고 태그와 검수 상태를 그대로 두는지 확인한다.
	@Test
	void refusesUnavailableTags() {
		Design design = design(syrup, oval, pink, knit);
		Map<String, FilterSource> before = sources(design);

		Stream.of(
			new DesignReviewRequest(List.of("NOPE"), List.of("OVAL"), List.of("PINK"), List.of("KNIT_NAIL")),
			new DesignReviewRequest(List.of("OVAL"), List.of("OVAL"), List.of("PINK"), List.of("KNIT_NAIL")),
			new DesignReviewRequest(List.of("FRENCH"), List.of("OVAL"), List.of("PINK"), List.of("CHRISTMAS_NAIL"))
		).forEach(request ->
			assertError(DesignErrorCode.INVALID_FILTER, () -> service.review(design.getId(), request)));

		assertEquals(before, sources(design));
		assertEquals(List.of(design.getId()), ids(service.getReviewList(false, null, null)));
	}

	// 없거나 삭제한 디자인은 검수할 수 없는지 확인한다.
	@Test
	void refusesMissingDesign() {
		Design deleted = design(syrup, oval, pink, knit);
		change(deleted, found -> found.delete(LocalDateTime.now()));
		DesignReviewRequest request =
			new DesignReviewRequest(List.of("SYRUP"), List.of("OVAL"), List.of("PINK"), List.of("KNIT_NAIL"));

		assertError(DesignErrorCode.DESIGN_NOT_FOUND, () -> service.review(deleted.getId(), request));
		assertError(DesignErrorCode.DESIGN_NOT_FOUND, () -> service.review(Long.MAX_VALUE, request));
	}

	// 잘못된 페이지 값은 거부하는지 확인한다.
	@Test
	void refusesInvalidPaging() {
		assertError(GlobalErrorCode.BAD_REQUEST, () -> service.getReviewList(false, null, 101));
		assertError(GlobalErrorCode.BAD_REQUEST, () -> service.getReviewList(false, 0L, null));
	}

	private static List<Long> ids(ReviewListResponse response) {
		return response.items().stream().map(ReviewItem::designId).toList();
	}

	private static List<String> codes(List<FilterItem> items) {
		return items.stream().map(FilterItem::code).toList();
	}

	private Map<String, FilterSource> sources(Design design) {
		return designFilters.findByDesign_IdIn(List.of(design.getId())).stream()
			.collect(Collectors.toMap(filter -> filter.getFilterOption().getCode(), DesignFilter::getSource));
	}

	private static void assertError(BaseErrorCode expected, Executable call) {
		assertEquals(expected, assertThrows(CustomException.class, call).getErrorCode());
	}

	private static FilterOption option(FilterType type, String code, boolean exposed) {
		return FilterOption.builder().filterType(type).code(code).label(code).exposed(exposed)
			.sortOrder(exposed ? 1 : 2).build();
	}

	private Design design(FilterOption... options) {
		Design design = persist(Design.builder().shop(shop).designImageUrl("designs/1/a.jpg").build());
		for (FilterOption option : options) {
			persist(DesignFilter.builder().design(design).filterOption(option).source(FilterSource.AI).build());
		}
		return design;
	}

	private void change(Design design, Consumer<Design> change) {
		transactionTemplate.executeWithoutResult(
			status -> change.accept(entityManager.find(Design.class, design.getId())));
	}

	private <T> T persist(T entity) {
		transactionTemplate.executeWithoutResult(status -> entityManager.persist(entity));
		return entity;
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	// 리뷰(ShopReview)가 예약을 참조하므로 예약과 견적 엔티티도 함께 등록한다.
	@EntityScan(basePackageClasses = {Shop.class, User.class, Reservation.class, Estimate.class, Design.class})
	@EnableJpaRepositories(basePackageClasses = {DesignFilterRepository.class, ShopRepository.class})
	@Import({AdminDesignService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
