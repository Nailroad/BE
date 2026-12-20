package nailroad.domain.admin.service;

import java.util.List;
import java.util.UUID;
import nailroad.domain.admin.dto.request.MagazineCreateRequest;
import nailroad.domain.admin.dto.request.MagazineUpdateRequest;
import nailroad.domain.admin.dto.response.AdminMagazineQueryResponse.Image;
import nailroad.domain.admin.dto.response.AdminMagazineQueryResponse.Item;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.magazine.code.MagazineErrorCode;
import nailroad.domain.magazine.entity.Magazine;
import nailroad.domain.magazine.repository.MagazineRepository;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.user.entity.User;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringJUnitConfig(AdminMagazinePersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class AdminMagazinePersistenceTest {

	private static final String CDN = "https://cdn.nailroad.test";
	private static final String COVER = "magazines/cover.jpg";
	private static final String SECOND = "magazines/second.jpg";

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "admin_magazine_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private AdminMagazineService service;
	@Autowired
	private MagazineRepository magazines;

	@AfterEach
	void cleanUp() {
		magazines.deleteAll();
	}

	// 매거진을 등록하면 바로 공개되고, 앞뒤 공백을 뺀 제목과 내용, 보낸 순서의 이미지와 등록 시각이 목록에 보이는지 확인한다.
	@Test
	void createsMagazine() {
		Long magazineId = create(" 말랑말랑 피치코어 ", " 손끝에 복숭아 한 입 ");

		Item item = getOnlyItem();
		assertNotNull(item.createdAt());
		assertEquals(new Item(magazineId, "말랑말랑 피치코어", "손끝에 복숭아 한 입",
			List.of(new Image(COVER, CDN + "/" + COVER), new Image(SECOND, CDN + "/" + SECOND)), true,
			item.createdAt()), item);
	}

	// 목록은 숨긴 매거진까지 최신순으로 보여주고 전체 개수를 세는지 확인한다.
	@Test
	void listsNewestFirst() {
		Long older = create("첫 매거진", "내용");
		Long newer = create("둘째 매거진", "내용");
		service.update(newer, new MagazineUpdateRequest(null, null, null, false));

		assertEquals(List.of(newer, older), service.getList().magazines().stream().map(Item::magazineId).toList());
		assertEquals(2, service.getList().totalCount());
	}

	// 일부 항목만 보내면 나머지는 기존 값을 유지하고, 이미지는 보낸 목록으로 통째로 바꾸는지 확인한다.
	@Test
	void updatesOnlySentFields() {
		Long magazineId = create("첫 매거진", "내용");
		Item before = getOnlyItem();

		service.update(magazineId, new MagazineUpdateRequest(null, null, null, false));
		assertEquals(new Item(magazineId, "첫 매거진", "내용", before.images(), false, before.createdAt()), getOnlyItem());

		service.update(magazineId, new MagazineUpdateRequest(" 새 제목 ", " 새 내용 ", List.of(SECOND), null));
		assertEquals(new Item(magazineId, "새 제목", "새 내용", List.of(new Image(SECOND, CDN + "/" + SECOND)), false,
			before.createdAt()), getOnlyItem());
	}

	// 매거진을 삭제하면 그 매거진만 사라지는지 확인한다.
	@Test
	void deletesMagazine() {
		Long magazineId = create("첫 매거진", "내용");
		Long other = create("둘째 매거진", "내용");

		service.delete(magazineId);

		assertEquals(other, getOnlyItem().magazineId());
	}

	// 없는 매거진은 수정하거나 삭제할 수 없는지 확인한다.
	@Test
	void refusesUnknownMagazine() {
		MagazineUpdateRequest request = new MagazineUpdateRequest("새 제목", null, null, null);

		assertEquals(MagazineErrorCode.NOT_FOUND,
			assertThrows(CustomException.class, () -> service.update(1_000L, request)).getErrorCode());
		assertEquals(MagazineErrorCode.NOT_FOUND,
			assertThrows(CustomException.class, () -> service.delete(1_000L)).getErrorCode());
	}

	private Long create(String title, String content) {
		return service.create(new MagazineCreateRequest(title, content, List.of(COVER, SECOND))).magazineId();
	}

	private Item getOnlyItem() {
		List<Item> items = service.getList().magazines();
		assertEquals(1, items.size());
		return items.getFirst();
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	// 매거진에 연결하는 디자인(MagazineDesign)이 샵을 참조하므로 샵과 관련 엔티티도 함께 등록한다.
	@EntityScan(basePackageClasses = {Magazine.class, Design.class, Shop.class, User.class, Reservation.class,
		Estimate.class})
	@EnableJpaRepositories(basePackageClasses = MagazineRepository.class)
	@Import({AdminMagazineService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {

		@Bean
		CloudFrontImageUrlService cloudFrontImageUrlService() {
			return new CloudFrontImageUrlService(CDN);
		}
	}
}
