package nailroad.domain.estimate.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.EstimateListFilter;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.enums.SlotTimeType;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.Shop.DayHours;
import nailroad.domain.shop.entity.ShopPrice;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.enums.ShopStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.config.JpaAuditingConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

/** 견적 쿼리(반경 내 후보 샵, 활성 요청 한도 샵, 샵 견적 목록)를 실제 PostgreSQL에서 확인한다. */
@SpringJUnitConfig(EstimateTargetQueryPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class EstimateTargetQueryPersistenceTest {

	/** 강남역 */
	private static final BigDecimal LAT = new BigDecimal("37.4979000");
	private static final BigDecimal LNG = new BigDecimal("127.0276000");
	/** 쿼리와 같은 지구 반지름(6371km) 기준 위도 1도의 거리 */
	private static final double KM_PER_LAT_DEGREE = 6371 * Math.PI / 180;
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 0);

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "estimate_target_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
		// 네이티브 쿼리는 default_schema를 따르지 않으므로, 커넥션의 search_path도 격리 스키마로 맞춘다.
		registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO " + schema);
	}

	@Autowired
	private ShopRepository shopRepository;
	@Autowired
	private EstimateResponseRepository estimateResponseRepository;
	@Autowired
	private EstimateScheduleRepository estimateScheduleRepository;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	/** 스키마는 클래스 단위로 공유되므로, 한 테스트가 만든 샵이 다른 테스트의 반경 조회에 섞이지 않게 비운다. */
	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> {
			entityManager.createQuery("delete from EstimateSchedule").executeUpdate();
			entityManager.createQuery("delete from Designer").executeUpdate();
			entityManager.createQuery("delete from EstimateResponse").executeUpdate();
			entityManager.createQuery("delete from Estimate").executeUpdate();
			entityManager.createQuery("delete from Design").executeUpdate();
			entityManager.createQuery("delete from ShopPrice").executeUpdate();
			entityManager.createQuery("delete from Shop").executeUpdate();
			entityManager.createQuery("delete from User").executeUpdate();
		});
	}

	// 반경 경계 안팎(1.4km / 1.6km)을 남북·동서로 가르고, 본인 샵·영업 중지·미승인 샵은 빼는지 확인합니다.
	@Test
	void findsOperatingPublicShopsInsideTheRadiusOnly() {
		Map<String, Long> ids = transactionTemplate.execute(status -> {
			User customer = persist(user("customer"));
			User owner = persist(user("owner"));
			Map<String, Long> saved = new HashMap<>();
			saved.put("north1.4", shop(owner, LAT.add(latKm(1.4)), LNG, ShopStatus.OPERATING, ShopApprovalStatus.APPROVED));
			saved.put("north1.6", shop(owner, LAT.add(latKm(1.6)), LNG, ShopStatus.OPERATING, ShopApprovalStatus.APPROVED));
			saved.put("east1.4", shop(owner, LAT, LNG.add(lngKm(1.4)), ShopStatus.OPERATING, ShopApprovalStatus.APPROVED));
			saved.put("east1.6", shop(owner, LAT, LNG.add(lngKm(1.6)), ShopStatus.OPERATING, ShopApprovalStatus.APPROVED));
			saved.put("own", shop(customer, LAT, LNG, ShopStatus.OPERATING, ShopApprovalStatus.APPROVED));
			saved.put("paused", shop(owner, LAT, LNG, ShopStatus.PAUSED, ShopApprovalStatus.APPROVED));
			saved.put("pending", shop(owner, LAT, LNG, ShopStatus.OPERATING, ShopApprovalStatus.PENDING));
			saved.put("customer", customer.getId());
			return saved;
		});

		List<Long> found = transactionTemplate.execute(status -> candidates(ids.get("customer"), 1.5).stream()
			.map(Shop::getId).sorted().toList());

		assertEquals(Stream.of(ids.get("north1.4"), ids.get("east1.4")).sorted().toList(), found);
	}

	// 가격, 디자인, 디자이너 중 하나라도 없는 샵은 지정샵과 여러 샵 후보에서 모두 빼고, 숨긴 디자인은 등록한 것으로 보는지 확인합니다.
	@Test
	void findsOnlyShopsWithCompletedRegistration() {
		List<String> shopNames = List.of("noPrice", "noDesigner", "deletedDesign", "hiddenDesign");
		Map<String, Long> ids = transactionTemplate.execute(status -> {
			User owner = persist(user("owner"));
			Map<String, Long> saved = new HashMap<>();
			for (String name : shopNames) {
				saved.put(name, activeShop(owner).getId());
			}
			entityManager.createQuery("delete from ShopPrice price where price.shop.id = :id")
				.setParameter("id", saved.get("noPrice")).executeUpdate();
			entityManager.createQuery("delete from Designer designer where designer.shop.id = :id")
				.setParameter("id", saved.get("noDesigner")).executeUpdate();
			entityManager.createQuery("update Design design set design.deletedAt = :now where design.shop.id = :id")
				.setParameter("now", NOW).setParameter("id", saved.get("deletedDesign")).executeUpdate();
			entityManager.createQuery("update Design design set design.visible = false where design.shop.id = :id")
				.setParameter("id", saved.get("hiddenDesign")).executeUpdate();
			saved.put("customer", persist(user("customer")).getId());
			return saved;
		});

		transactionTemplate.executeWithoutResult(status -> {
			assertEquals(List.of(ids.get("hiddenDesign")),
				candidates(ids.get("customer"), 1.5).stream().map(Shop::getId).toList());
			assertEquals(List.of(ids.get("hiddenDesign")),
				shopNames.stream().flatMap(name -> shopRepository.findEstimateShop(ids.get(name)).stream())
					.map(Shop::getId).toList());
		});
	}

	// 활성 요청(만료 전 PENDING / PROPOSED)이 2건인 샵만 돌려주고,
	// 만료된 요청·만료된 사장님 견적서·거절·다른 고객 요청은 세지 않는지 확인합니다.
	@Test
	void returnsOnlyShopsWhereTheCustomerHoldsTwoActiveRequests() {
		Map<String, Long> ids = transactionTemplate.execute(status -> {
			User customer = persist(user("customer"));
			User other = persist(user("other"));
			User owner = persist(user("owner"));
			Shop full = activeShop(owner);
			Shop expired = activeShop(owner);
			Shop proposalExpired = activeShop(owner);
			Shop declined = activeShop(owner);
			Shop othersOnly = activeShop(owner);

			respond(customer, full, EstimateResponseStatus.PENDING, NOW.plusHours(3));
			respond(customer, full, EstimateResponseStatus.PROPOSED, NOW.plusHours(20));
			respond(customer, expired, EstimateResponseStatus.PENDING, NOW.plusHours(3));
			respond(customer, expired, EstimateResponseStatus.PENDING, NOW.minusMinutes(1));
			// 견적서를 받고 24시간 안에 고르지 않은 요청은 더 이상 활성이 아니다.
			respond(customer, proposalExpired, EstimateResponseStatus.PROPOSED, NOW.plusHours(3));
			respond(customer, proposalExpired, EstimateResponseStatus.PROPOSED, NOW.minusMinutes(1));
			respond(customer, declined, EstimateResponseStatus.PROPOSED, NOW.plusHours(3));
			respond(customer, declined, EstimateResponseStatus.DECLINED, NOW.plusHours(3));
			respond(other, othersOnly, EstimateResponseStatus.PENDING, NOW.plusHours(3));
			respond(other, othersOnly, EstimateResponseStatus.PENDING, NOW.plusHours(3));
			return Map.of("customer", customer.getId(), "full", full.getId(), "expired", expired.getId(),
				"proposalExpired", proposalExpired.getId(), "declined", declined.getId(),
				"othersOnly", othersOnly.getId());
		});

		Set<Long> atLimit = estimateResponseRepository.findShopIdsAtActiveLimit(ids.get("customer"),
			List.of(ids.get("full"), ids.get("expired"), ids.get("proposalExpired"), ids.get("declined"),
				ids.get("othersOnly")), NOW, 2);

		assertEquals(Set.of(ids.get("full")), atLimit);
	}

	// 상태 탭별로 이 샵의 응답만 최신순으로 돌려주고,
	// 응답 만료 시각이 지난 PENDING / PROPOSED는 만료/거절 탭으로 가는지 확인합니다.
	@Test
	void filtersShopEstimatesByDisplayedStatus() {
		Map<String, Long> ids = transactionTemplate.execute(status -> {
			User customer = persist(user("customer"));
			User owner = persist(user("owner"));
			Shop shop = activeShop(owner);
			Shop otherShop = activeShop(owner);
			Map<String, Long> saved = new HashMap<>();
			saved.put("shop", shop.getId());
			saved.put("livePending", respond(customer, shop, EstimateResponseStatus.PENDING, NOW.plusHours(3)));
			saved.put("expiredPending", respond(customer, shop, EstimateResponseStatus.PENDING, NOW));
			saved.put("proposed", respond(customer, shop, EstimateResponseStatus.PROPOSED, NOW.plusHours(20)));
			saved.put("expiredProposal", respond(customer, shop, EstimateResponseStatus.PROPOSED, NOW));
			saved.put("declined", respond(customer, shop, EstimateResponseStatus.DECLINED, NOW.plusHours(3)));
			saved.put("autoClosed", respond(customer, shop, EstimateResponseStatus.AUTO_CLOSED, NOW.plusHours(3)));
			respond(customer, otherShop, EstimateResponseStatus.PENDING, NOW.plusHours(3));
			return saved;
		});

		assertEquals(List.of(ids.get("autoClosed"), ids.get("declined"), ids.get("expiredProposal"),
			ids.get("proposed"), ids.get("expiredPending"), ids.get("livePending")),
			shopPage(ids.get("shop"), EstimateListFilter.ALL));
		assertEquals(List.of(ids.get("livePending")), shopPage(ids.get("shop"), EstimateListFilter.PENDING));
		assertEquals(List.of(ids.get("proposed")), shopPage(ids.get("shop"), EstimateListFilter.PROPOSED));
		assertEquals(List.of(ids.get("autoClosed"), ids.get("declined"), ids.get("expiredProposal"),
			ids.get("expiredPending")), shopPage(ids.get("shop"), EstimateListFilter.CLOSED));
	}

	// 커서보다 작은 ID만 size만큼 가져오고, 다음 페이지가 있는지 알려주는지 확인합니다.
	@Test
	void pagesShopEstimatesByCursor() {
		Map<String, Long> ids = transactionTemplate.execute(status -> {
			User customer = persist(user("customer"));
			Shop shop = activeShop(persist(user("owner")));
			return Map.of("shop", shop.getId(),
				"first", respond(customer, shop, EstimateResponseStatus.PENDING, NOW.plusHours(3)),
				"second", respond(customer, shop, EstimateResponseStatus.PENDING, NOW.plusHours(3)),
				"third", respond(customer, shop, EstimateResponseStatus.PENDING, NOW.plusHours(3)));
		});

		Slice<EstimateResponse> page = transactionTemplate.execute(status -> estimateResponseRepository.findShopPage(
			ids.get("shop"), ids.get("third"), NOW, EstimateListFilter.ALL.getStatuses(), PageRequest.ofSize(1)));

		assertEquals(List.of(ids.get("second")), page.map(EstimateResponse::getId).toList());
		assertTrue(page.hasNext());
	}

	// 상세 조회는 이 샵의 응답만 견적·고객과 함께 가져오고, 다른 샵의 응답이면 비어 있는지 확인합니다.
	@Test
	void findsShopDetailOnlyForItsOwnShop() {
		Map<String, Long> ids = transactionTemplate.execute(status -> {
			User customer = persist(user("customer"));
			User owner = persist(user("owner"));
			Shop shop = activeShop(owner);
			Shop otherShop = activeShop(owner);
			return Map.of("shop", shop.getId(), "otherShop", otherShop.getId(),
				"response", respond(customer, shop, EstimateResponseStatus.PENDING, NOW.plusHours(3)));
		});

		EstimateResponse found = transactionTemplate.execute(status -> {
			EstimateResponse response = estimateResponseRepository.findShopDetail(ids.get("response"), ids.get("shop"))
				.orElseThrow();
			entityManager.detach(response);
			return response;
		});

		assertEquals(ids.get("response"), found.getId());
		// 트랜잭션 밖에서도 읽히면 견적과 고객을 함께 가져온 것이다.
		assertTrue(found.getEstimate().getUser().getProviderUserId().startsWith("customer-"));
		Boolean hiddenFromOtherShop = transactionTemplate.execute(status -> estimateResponseRepository
			.findShopDetail(ids.get("response"), ids.get("otherShop")).isEmpty());
		assertEquals(Boolean.TRUE, hiddenFromOtherShop);
	}

	// 견적서의 예약 가능 일정을 디자이너와 함께 시작 시각 순으로 가져오는지 확인합니다.
	@Test
	void findsProposalSchedulesInStartOrder() {
		LocalDateTime day = NOW.toLocalDate().plusDays(2).atStartOfDay();
		Long responseId = transactionTemplate.execute(status -> {
			User customer = persist(user("customer"));
			Shop shop = activeShop(persist(user("owner")));
			Designer designer = persist(Designer.builder().shop(shop).name("서연").build());
			EstimateResponse response = entityManager.find(EstimateResponse.class,
				respond(customer, shop, EstimateResponseStatus.PROPOSED, NOW.plusHours(20)));
			persist(EstimateSchedule.builder().estimateResponse(response).designer(designer)
				.startsAt(day.plusHours(15)).endsAt(day.plusHours(17)).build());
			persist(EstimateSchedule.builder().estimateResponse(response).designer(designer)
				.startsAt(day.plusHours(12)).endsAt(day.plusHours(14)).build());
			return response.getId();
		});

		List<EstimateSchedule> schedules = transactionTemplate.execute(status -> {
			List<EstimateSchedule> found = estimateScheduleRepository.findAllWithDesigner(responseId);
			entityManager.clear();
			return found;
		});

		assertEquals(List.of(day.plusHours(12), day.plusHours(15)),
			schedules.stream().map(EstimateSchedule::getStartsAt).toList());
		assertEquals("서연", schedules.getFirst().getDesigner().getName());
	}

	// 답변용 잠금 조회가 이 샵의 응답만 가져오고, 시술 불가 사유와 시간 무관 일정이 저장되는지 확인합니다.
	@Test
	void storesDeclineReasonAndAnyTimeSchedule() {
		LocalDateTime day = NOW.toLocalDate().plusDays(2).atStartOfDay();
		Map<String, Long> ids = transactionTemplate.execute(status -> {
			User customer = persist(user("customer"));
			User owner = persist(user("owner"));
			Shop shop = activeShop(owner);
			Shop otherShop = activeShop(owner);
			Designer designer = persist(Designer.builder().shop(shop).name("서연").build());
			Long declined = respond(customer, shop, EstimateResponseStatus.PENDING, NOW.plusHours(3));
			Long proposed = respond(customer, shop, EstimateResponseStatus.PENDING, NOW.plusHours(3));
			assertTrue(estimateResponseRepository.findShopResponseForUpdate(declined, otherShop.getId()).isEmpty());
			estimateResponseRepository.findShopResponseForUpdate(declined, shop.getId()).orElseThrow()
				.decline("디자인 시술이 어려워요", NOW);
			EstimateResponse response = estimateResponseRepository.findShopResponseForUpdate(proposed, shop.getId())
				.orElseThrow();
			persist(EstimateSchedule.builder().estimateResponse(response).designer(designer)
				.startsAt(day.plusHours(10)).endsAt(day.plusHours(20)).timeType(SlotTimeType.ANY).build());
			return Map.of("declined", declined, "proposed", proposed);
		});

		transactionTemplate.executeWithoutResult(status -> {
			entityManager.clear();
			EstimateResponse declined = entityManager.find(EstimateResponse.class, ids.get("declined"));
			assertEquals(EstimateResponseStatus.DECLINED, declined.getStatus());
			assertEquals("디자인 시술이 어려워요", declined.getDeclineReason());
			assertEquals(SlotTimeType.ANY,
				estimateScheduleRepository.findAllWithDesigner(ids.get("proposed")).getFirst().getTimeType());
		});
	}

	private List<Long> shopPage(Long shopId, EstimateListFilter filter) {
		return transactionTemplate.execute(status -> estimateResponseRepository.findShopPage(shopId, Long.MAX_VALUE,
			NOW, filter.getStatuses(), PageRequest.ofSize(20)).map(EstimateResponse::getId).toList());
	}

	/** 서비스가 쓰는 것과 같은 사각형 계산(default 메서드)으로 후보를 조회한다. */
	private List<Shop> candidates(Long userId, double radiusKm) {
		return shopRepository.findEstimateCandidatesInRadius(userId, LAT, LNG, radiusKm);
	}

	private static BigDecimal latKm(double km) {
		return BigDecimal.valueOf(km / KM_PER_LAT_DEGREE).setScale(7, RoundingMode.HALF_UP);
	}

	private static BigDecimal lngKm(double km) {
		double kmPerLngDegree = KM_PER_LAT_DEGREE * Math.cos(Math.toRadians(LAT.doubleValue()));
		return BigDecimal.valueOf(km / kmPerLngDegree).setScale(7, RoundingMode.HALF_UP);
	}

	private Shop activeShop(User owner) {
		return entityManager.find(Shop.class, shop(owner, LAT, LNG, ShopStatus.OPERATING, ShopApprovalStatus.APPROVED));
	}

	/** 공개 조회 조건(승인, 영업시간, 이미지)과 등록 단계(가격, 디자인, 디자이너)를 채운 샵을 저장하고 ID를 돌려준다. */
	private Long shop(User owner, BigDecimal lat, BigDecimal lng, ShopStatus status, ShopApprovalStatus approval) {
		Map<DayOfWeek, DayHours> hours = new EnumMap<>(DayOfWeek.class);
		for (DayOfWeek day : DayOfWeek.values()) {
			hours.put(day, new DayHours(false, LocalTime.of(10, 0), LocalTime.of(20, 0)));
		}
		Shop shop = persist(Shop.builder().user(owner).shopName("샵").latitude(lat).longitude(lng)
			.businessHour(hours).shopImage(List.of("shops/a.jpg"))
			.status(status).approvalStatus(approval).build());
		persist(ShopPrice.builder().shop(shop).serviceName("기본 젤네일").servicePrice(68000).build());
		persist(Design.builder().shop(shop).designImageUrl("designs/a.jpg").build());
		persist(Designer.builder().shop(shop).name("민서").build());
		return shop.getId();
	}

	/** 응답마다 견적을 따로 만든다(estimate_id + shop_id 유니크). 활성·만료 여부는 응답의 만료 시각으로 정해진다. */
	private Long respond(User customer, Shop shop, EstimateResponseStatus status, LocalDateTime expiresAt) {
		Estimate estimate = persist(Estimate.builder().user(customer).estimateImageUrl("estimates/x.jpg")
			.requestType(EstimateRequestType.REGION)
			.preferredSlots(List.of(PreferredSlot.anyTime(NOW.toLocalDate().plusDays(1))))
			.expiresAt(expiresAt).removalType(RemovalType.NONE).build());
		return persist(EstimateResponse.builder().estimate(estimate).shop(shop).status(status).expiresAt(expiresAt)
			.build()).getId();
	}

	private User user(String prefix) {
		return User.builder().authProvider(AuthProvider.KAKAO)
			.providerUserId(prefix + "-" + UUID.randomUUID()).build();
	}

	private <T> T persist(T entity) {
		entityManager.persist(entity);
		entityManager.flush();
		return entity;
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackages = "nailroad.domain")
	@EnableJpaRepositories(basePackageClasses = {ShopRepository.class, EstimateResponseRepository.class})
	@Import(JpaAuditingConfig.class)
	static class PersistenceConfig {
	}
}
