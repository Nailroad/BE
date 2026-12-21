package nailroad.domain.magazine.service;

import java.util.List;
import java.util.UUID;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.magazine.code.MagazineErrorCode;
import nailroad.domain.magazine.dto.MagazineQueryResponse.Detail;
import nailroad.domain.magazine.dto.MagazineQueryResponse.Item;
import nailroad.domain.magazine.dto.MagazineQueryResponse.ListResponse;
import nailroad.domain.magazine.entity.Magazine;
import nailroad.domain.magazine.repository.MagazineRepository;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringJUnitConfig(MagazinePersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class MagazinePersistenceTest {

	private static final String CDN = "https://cdn.nailroad.test";
	private static final String COVER = "magazines/cover.jpg";
	private static final String SECOND = "magazines/second.jpg";

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "magazine_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private MagazineService service;
	@Autowired
	private MagazineRepository magazines;

	@AfterEach
	void cleanUp() {
		magazines.deleteAll();
	}

	// 공개된 매거진만 최신순으로 나눠 조회하고, nextCursor로 다음 페이지를 이어서 조회하는지 확인한다.
	@Test
	void pagesVisibleMagazines() {
		Long oldest = save(true);
		Long middle = save(true);
		save(false);
		Long newest = save(true);

		assertEquals(new ListResponse(List.of(item(newest), item(middle)), 2, true, middle), service.getList(null, 2));
		assertEquals(new ListResponse(List.of(item(oldest)), 2, false, null), service.getList(middle, 2));
	}

	// 매거진이 없으면 빈 목록을 주고, size는 기본 20, 최대 100까지 쓸 수 있는지 확인한다.
	@Test
	void getsEmptyListWithDefaultAndMaxSize() {
		assertEquals(new ListResponse(List.of(), 20, false, null), service.getList(null, null));
		assertEquals(100, service.getList(null, 100).size());
	}

	// size가 1보다 작거나 100보다 크면, 또는 cursor가 1보다 작으면 거절하는지 확인한다.
	@ParameterizedTest
	@CsvSource({", 0", ", 101", "0, 20"})
	void refusesInvalidPage(Long cursor, Integer size) {
		assertEquals(GlobalErrorCode.BAD_REQUEST,
			assertThrows(CustomException.class, () -> service.getList(cursor, size)).getErrorCode());
	}

	// 상세는 이미지를 등록한 순서대로 모두 보여주는지 확인한다.
	@Test
	void getsDetail() {
		Long magazineId = save(true);

		assertEquals(new Detail(magazineId, "말랑말랑 피치코어", "손끝에 복숭아 한 입",
			List.of(CDN + "/" + COVER, CDN + "/" + SECOND)), service.getDetail(magazineId));
	}

	// 숨겼거나 없는 매거진은 상세를 볼 수 없는지 확인한다.
	@Test
	void hidesPrivateOrUnknownMagazine() {
		for (Long magazineId : List.of(save(false), 1_000L)) {
			assertEquals(MagazineErrorCode.NOT_FOUND,
				assertThrows(CustomException.class, () -> service.getDetail(magazineId)).getErrorCode());
		}
	}

	private Long save(boolean visible) {
		Magazine magazine = new Magazine("말랑말랑 피치코어", "손끝에 복숭아 한 입", List.of(COVER, SECOND));
		magazine.update(null, null, null, visible);
		return magazines.save(magazine).getId();
	}

	private Item item(Long magazineId) {
		return new Item(magazineId, "말랑말랑 피치코어", CDN + "/" + COVER);
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	// 매거진에 연결하는 디자인(MagazineDesign)이 샵을 참조하므로 샵과 관련 엔티티도 함께 등록한다.
	@EntityScan(basePackageClasses = {Magazine.class, Design.class, Shop.class, User.class, Reservation.class,
		Estimate.class})
	@EnableJpaRepositories(basePackageClasses = MagazineRepository.class)
	@Import({MagazineService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {

		@Bean
		CloudFrontImageUrlService cloudFrontImageUrlService() {
			return new CloudFrontImageUrlService(CDN);
		}
	}
}
