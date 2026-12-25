package nailroad.domain.estimate.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.config.JpaAuditingConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

/** 견적 요청의 디자인 연결, 반경, 희망 일정(JSON)이 실제 PostgreSQL에 저장되고 그대로 읽히는지 확인한다. */
@SpringJUnitConfig(EstimatePersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class EstimatePersistenceTest {

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "estimate_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;

	// 디자인에서 요청한 지정샵 견적: 디자인 연결과 시간 무관·시간 지정 일정이 함께 저장되는지 확인합니다.
	@Test
	void storesDesignAndPreferredSlotsFromDesignRequest() {
		List<PreferredSlot> slots = List.of(
			PreferredSlot.anyTime(LocalDate.of(2026, 12, 3)),
			PreferredSlot.range(LocalDate.of(2026, 12, 4), LocalTime.of(13, 0), LocalTime.of(17, 30)));

		Long estimateId = transactionTemplate.execute(status -> {
			User customer = persist(user("customer"));
			Shop shop = persist(Shop.builder().user(persist(user("owner"))).shopName("민서네일")
				.approvalStatus(ShopApprovalStatus.APPROVED).build());
			Design design = persist(Design.builder().shop(shop).name("glitter")
				.designImageUrl("designs/glitter.jpg").build());
			return persist(Estimate.builder()
				.user(customer)
				.design(design)
				.estimateImageUrl(design.getDesignImageUrl())
				.requestType(EstimateRequestType.SINGLE)
				.preferredSlots(slots)
				.expiresAt(LocalDateTime.of(2026, 12, 2, 23, 59))
				.extensionRequired(true)
				.extensionCount(10)
				.removalType(RemovalType.SAME_SALON)
				.removalItems(List.of(RemovalItem.GEL, RemovalItem.EXTENSION))
				.customerRequest("손톱이 짧아요")
				.build()).getId();
		});

		transactionTemplate.executeWithoutResult(status -> {
			entityManager.clear();
			Estimate found = entityManager.find(Estimate.class, estimateId);
			assertEquals("glitter", found.getDesign().getName());
			assertEquals("designs/glitter.jpg", found.getEstimateImageUrl());
			assertEquals(slots, found.getPreferredSlots());
			assertEquals(10, found.getExtensionCount());
			assertEquals(List.of(RemovalItem.GEL, RemovalItem.EXTENSION), found.getRemovalItems());
			assertNull(found.getRadiusKm());
		});
	}

	// 직접 업로드한 여러 샵 견적: 디자인 없이 반경과 위치가 저장되는지 확인합니다.
	@Test
	void storesRadiusWithoutDesignForUploadedRegionRequest() {
		Long estimateId = transactionTemplate.execute(status -> {
			User customer = persist(user("customer"));
			return persist(Estimate.builder()
				.user(customer)
				.estimateImageUrl("estimates/" + customer.getId() + "/upload.jpg")
				.requestType(EstimateRequestType.REGION)
				.preferredSlots(List.of(PreferredSlot.anyTime(LocalDate.of(2026, 12, 3))))
				.expiresAt(LocalDateTime.of(2026, 12, 2, 23, 59))
				.latitude(new BigDecimal("37.5563000"))
				.longitude(new BigDecimal("126.9236000"))
				.selectedLocation("서울 마포구 양화로 123")
				.radiusKm(0.5)
				.removalType(RemovalType.NONE)
				.build()).getId();
		});

		transactionTemplate.executeWithoutResult(status -> {
			entityManager.clear();
			Estimate found = entityManager.find(Estimate.class, estimateId);
			assertNull(found.getDesign());
			assertEquals(0.5, found.getRadiusKm());
			assertEquals(List.of(PreferredSlot.anyTime(LocalDate.of(2026, 12, 3))), found.getPreferredSlots());
		});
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
	@Import(JpaAuditingConfig.class)
	static class PersistenceConfig {
	}
}
