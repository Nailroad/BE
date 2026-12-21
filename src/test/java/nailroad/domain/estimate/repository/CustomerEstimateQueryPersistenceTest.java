package nailroad.domain.estimate.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.CustomerEstimateFilter;
import nailroad.domain.estimate.enums.CustomerEstimateStatus;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.config.JpaAuditingConfig;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

/** 고객 견적 목록 쿼리를 실제 PostgreSQL에서 확인한다: 상태 탭 조건이 견적 상태 계산(CustomerEstimateStatus.of)과 같은지. */
@SpringJUnitConfig(CustomerEstimateQueryPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class CustomerEstimateQueryPersistenceTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 0);
	private static final LocalDateTime LIVE = NOW.plusHours(3);
	private static final LocalDateTime PAST = NOW.minusMinutes(1);

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "customer_estimate_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private EstimateRepository estimateRepository;
	@Autowired
	private EstimateResponseRepository estimateResponseRepository;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	private Long customerId;
	/** 시나리오 이름 → 견적 ID. 만든 순서(= ID 오름차순)를 지킨다. */
	private Map<String, Long> estimates;

	@BeforeEach
	void setUp() {
		estimates = new LinkedHashMap<>();
		transactionTemplate.executeWithoutResult(status -> {
			User customer = persist(user("customer"));
			customerId = customer.getId();
			User owner = persist(user("owner"));
			Shop shopA = persist(shop(owner));
			Shop shopB = persist(shop(owner));
			Designer designer = persist(Designer.builder().shop(shopA).name("서연").build());

			// 답변을 기다리는 샵만 있다 → 견적 요청
			estimate("requested", customer, respond(shopA, EstimateResponseStatus.PENDING, LIVE));
			// 대기 중인 샵과 유효한 견적서가 함께 있다 → 견적 도착
			estimate("arrived", customer, respond(shopA, EstimateResponseStatus.PENDING, LIVE),
				respond(shopB, EstimateResponseStatus.PROPOSED, LIVE));
			// 견적서는 만료됐고 나머지는 자동 종료됐지만 예약이 진행 중이다 → 예약 완료
			Estimate reserved = estimate("reserved", customer, respond(shopA, EstimateResponseStatus.PROPOSED, PAST),
				respond(shopB, EstimateResponseStatus.AUTO_CLOSED, LIVE));
			reserve(reserved, customer, designer, ReservationStatus.CONFIRMED);
			// 예약이 취소됐고 견적서가 아직 유효하다 → 다시 견적 도착
			Estimate cancelled = estimate("reservationCancelled", customer,
				respond(shopA, EstimateResponseStatus.PROPOSED, LIVE));
			reserve(cancelled, customer, designer, ReservationStatus.CANCELLED);
			// 모든 샵이 거절했다 → 견적 거절
			estimate("declined", customer, respond(shopA, EstimateResponseStatus.DECLINED, LIVE),
				respond(shopB, EstimateResponseStatus.DECLINED, LIVE));
			// 아무도 답하지 않고 요청이 만료됐다 → 견적 만료
			estimate("expired", customer, respond(shopA, EstimateResponseStatus.PENDING, PAST));
			// 견적서는 만료됐고 다른 샵은 거절했다 → 견적 만료
			estimate("proposalExpired", customer, respond(shopA, EstimateResponseStatus.PROPOSED, PAST),
				respond(shopB, EstimateResponseStatus.DECLINED, LIVE));
			// 다른 고객의 견적은 보이지 않는다
			estimate("otherCustomer", persist(user("other")), respond(shopA, EstimateResponseStatus.PENDING, LIVE));
		});
	}

	@AfterEach
	void cleanUp() {
		transactionTemplate.executeWithoutResult(status -> List.of("Reservation", "EstimateSchedule",
				"EstimateResponse", "Estimate", "Designer", "Shop", "User")
			.forEach(entity -> entityManager.createQuery("delete from " + entity).executeUpdate()));
	}

	// 탭마다 맞는 견적만 최신순으로 나오고, 다른 고객의 견적은 어느 탭에도 없는지 확인합니다.
	@Test
	void filtersEstimatesByEstimateStatus() {
		assertEquals(ids("proposalExpired", "expired", "declined", "reservationCancelled", "reserved", "arrived",
			"requested"), page(CustomerEstimateFilter.ALL));
		assertEquals(ids("requested"), page(CustomerEstimateFilter.REQUESTED));
		assertEquals(ids("reservationCancelled", "arrived"), page(CustomerEstimateFilter.ARRIVED));
		assertEquals(ids("reserved"), page(CustomerEstimateFilter.RESERVED));
		assertEquals(ids("proposalExpired", "expired", "declined"), page(CustomerEstimateFilter.CLOSED));
	}

	// 목록 항목의 상태(응답 일괄 조회 + 예약 여부 + CustomerEstimateStatus.of)가 쿼리의 탭 조건과 같은지 확인합니다.
	@Test
	void computesTheSameStatusAsTheQuery() {
		Map<Long, CustomerEstimateStatus> computed = transactionTemplate.execute(status -> {
			List<Long> ids = page(CustomerEstimateFilter.ALL);
			Map<Long, List<EstimateResponse>> responses = estimateResponseRepository.findAllWithShopByEstimateIds(ids)
				.stream().collect(Collectors.groupingBy(response -> response.getEstimate().getId()));
			Set<Long> reserved = estimateRepository.findReservedIds(ids);
			return ids.stream().collect(Collectors.toMap(id -> id,
				id -> CustomerEstimateStatus.of(reserved.contains(id), responses.get(id), NOW)));
		});

		assertEquals(Map.of(
			estimates.get("requested"), CustomerEstimateStatus.REQUESTED,
			estimates.get("arrived"), CustomerEstimateStatus.ARRIVED,
			estimates.get("reserved"), CustomerEstimateStatus.RESERVED,
			estimates.get("reservationCancelled"), CustomerEstimateStatus.ARRIVED,
			estimates.get("declined"), CustomerEstimateStatus.DECLINED,
			estimates.get("expired"), CustomerEstimateStatus.EXPIRED,
			estimates.get("proposalExpired"), CustomerEstimateStatus.EXPIRED), computed);
		for (CustomerEstimateFilter filter : CustomerEstimateFilter.values()) {
			List<Long> expected = page(CustomerEstimateFilter.ALL).stream()
				.filter(id -> filter.includes(computed.get(id))).toList();
			assertEquals(expected, page(filter), filter.name());
		}
	}

	// cursor보다 작은 ID부터 한 페이지를 가져오고, 남은 견적이 있으면 다음 페이지가 있다고 알려주는지 확인합니다.
	@Test
	void pagesByCursor() {
		Slice<Estimate> page = transactionTemplate.execute(status -> estimateRepository.findCustomerPage(customerId,
			estimates.get("declined"), NOW, CustomerEstimateFilter.ALL, PageRequest.ofSize(2)));

		assertEquals(ids("reservationCancelled", "reserved"), page.map(Estimate::getId).toList());
		assertTrue(page.hasNext());

		Slice<Estimate> last = transactionTemplate.execute(status -> estimateRepository.findCustomerPage(customerId,
			estimates.get("arrived"), NOW, CustomerEstimateFilter.ALL, PageRequest.ofSize(2)));
		assertEquals(ids("requested"), last.map(Estimate::getId).toList());
		assertFalse(last.hasNext());
	}

	// 관리자 목록은 고객을 가리지 않고 모든 견적을 같은 탭 규칙으로 최신순으로 보여주는지 확인합니다.
	@Test
	void listsEveryCustomersEstimatesForAdmin() {
		assertEquals(ids("otherCustomer", "proposalExpired", "expired", "declined", "reservationCancelled", "reserved",
			"arrived", "requested"), adminPage(CustomerEstimateFilter.ALL));
		assertEquals(ids("otherCustomer", "requested"), adminPage(CustomerEstimateFilter.REQUESTED));
		assertEquals(ids("reserved"), adminPage(CustomerEstimateFilter.RESERVED));
	}

	// 목록 쿼리가 고객을 함께 가져와, 관리자 목록에서 견적마다 고객을 다시 조회하지 않는지 확인합니다.
	@Test
	void fetchesCustomersWithThePage() {
		Boolean customersLoaded = transactionTemplate.execute(status -> estimateRepository.findAdminPage(
				Long.MAX_VALUE, NOW, CustomerEstimateFilter.ALL, PageRequest.ofSize(20)).stream()
			.allMatch(estimate -> Hibernate.isInitialized(estimate.getUser())));

		assertTrue(customersLoaded);
	}

	private List<Long> adminPage(CustomerEstimateFilter filter) {
		return transactionTemplate.execute(status -> estimateRepository.findAdminPage(Long.MAX_VALUE, NOW, filter,
			PageRequest.ofSize(20)).map(Estimate::getId).toList());
	}

	private List<Long> page(CustomerEstimateFilter filter) {
		return transactionTemplate.execute(status -> estimateRepository.findCustomerPage(customerId, Long.MAX_VALUE,
			NOW, filter, PageRequest.ofSize(20)).map(Estimate::getId).toList());
	}

	private List<Long> ids(String... names) {
		return java.util.Arrays.stream(names).map(estimates::get).toList();
	}

	private Estimate estimate(String name, User customer, EstimateResponse... responses) {
		Estimate estimate = persist(Estimate.builder().user(customer).estimateImageUrl("estimates/x.jpg")
			.requestType(EstimateRequestType.REGION)
			.preferredSlots(List.of(PreferredSlot.anyTime(NOW.toLocalDate().plusDays(2))))
			.expiresAt(LIVE).removalType(RemovalType.NONE).build());
		for (EstimateResponse response : responses) {
			entityManager.persist(EstimateResponse.builder().estimate(estimate).shop(response.getShop())
				.status(response.getStatus()).expiresAt(response.getExpiresAt()).build());
		}
		entityManager.flush();
		estimates.put(name, estimate.getId());
		return estimate;
	}

	/** 저장하기 전의 응답 모양(샵·상태·만료 시각)만 담는다. estimate()에서 견적에 붙여 저장한다. */
	private static EstimateResponse respond(Shop shop, EstimateResponseStatus status, LocalDateTime expiresAt) {
		return EstimateResponse.builder().shop(shop).status(status).expiresAt(expiresAt).build();
	}

	/** 견적의 첫 응답에 일정을 만들고 그 일정으로 예약한다. */
	private void reserve(Estimate estimate, User customer, Designer designer, ReservationStatus status) {
		EstimateResponse response = entityManager.createQuery(
				"select response from EstimateResponse response where response.estimate = :estimate order by response.id",
				EstimateResponse.class)
			.setParameter("estimate", estimate).setMaxResults(1).getSingleResult();
		LocalDateTime startsAt = NOW.toLocalDate().plusDays(2).atTime(12, 0);
		EstimateSchedule schedule = persist(EstimateSchedule.builder().estimateResponse(response).designer(designer)
			.startsAt(startsAt).endsAt(startsAt.plusHours(3)).build());
		persist(Reservation.builder().user(customer).estimateSchedule(schedule).status(status)
			.startsAt(startsAt).endsAt(startsAt.plusMinutes(90)).build());
	}

	private static Shop shop(User owner) {
		return Shop.builder().user(owner).shopName("샵").shopAddress("서울특별시 서대문구 이대로 21")
			.approvalStatus(ShopApprovalStatus.APPROVED).build();
	}

	private static User user(String prefix) {
		return User.builder().authProvider(AuthProvider.KAKAO).providerUserId(prefix + "-" + UUID.randomUUID())
			.build();
	}

	private <T> T persist(T entity) {
		entityManager.persist(entity);
		entityManager.flush();
		return entity;
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackages = "nailroad.domain")
	@EnableJpaRepositories(basePackageClasses = EstimateRepository.class)
	@Import(JpaAuditingConfig.class)
	static class PersistenceConfig {
	}
}
