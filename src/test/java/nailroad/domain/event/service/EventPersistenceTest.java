package nailroad.domain.event.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import nailroad.domain.design.entity.Design;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.event.code.EventErrorCode;
import nailroad.domain.event.dto.EventQueryResponse.Banner;
import nailroad.domain.event.dto.EventQueryResponse.Detail;
import nailroad.domain.event.entity.Event;
import nailroad.domain.event.repository.EventRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.ClockConfig;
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
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringJUnitConfig(EventPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class EventPersistenceTest {

	private static final String CDN = "https://cdn.nailroad.test";
	private static final String IMAGE_KEY = "events/banner.jpg";
	private static final String DETAIL_KEY = "events/detail-1.jpg";
	private static final String SECOND_DETAIL_KEY = "events/detail-2.jpg";
	private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "event_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private EventService service;
	@Autowired
	private EventRepository events;
	@Autowired
	private ShopRepository shops;
	@Autowired
	private UserRepository users;

	@AfterEach
	void cleanUp() {
		events.deleteAll();
		shops.deleteAll();
		users.deleteAll();
	}

	// 배너는 노출 순서대로, 순서가 같으면 최근 등록순으로 보여주고, 연결한 샵이 있으면 샵 ID도 내려주는지 확인한다.
	@Test
	void listsBannersInDisplayOrder() {
		User owner = users.save(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("owner").build());
		Shop shop = shops.save(Shop.builder().user(owner).shopName("민서네일").build());
		Long last = save(2, TODAY, TODAY, true, shop);
		Long olderFirst = save(1, TODAY, TODAY, true);
		Long newerFirst = save(1, TODAY, TODAY, true);

		String imageUrl = CDN + "/" + IMAGE_KEY;
		assertEquals(List.of(new Banner(newerFirst, imageUrl, null), new Banner(olderFirst, imageUrl, null),
			new Banner(last, imageUrl, shop.getId())), service.getBanners());
	}

	// 시작일과 종료일 당일에는 배너와 상세를 모두 볼 수 있는지 확인한다. 상세 이미지는 저장한 순서대로 내려준다.
	@Test
	void showsEventsWithinPeriod() {
		Long startsToday = save(1, TODAY, TODAY.plusDays(1), true);
		Long endsToday = save(2, TODAY.minusDays(1), TODAY, true);

		assertEquals(List.of(startsToday, endsToday), service.getBanners().stream().map(Banner::eventId).toList());
		assertEquals(new Detail(startsToday, "오픈 이벤트", CDN + "/" + IMAGE_KEY,
				List.of(CDN + "/" + DETAIL_KEY, CDN + "/" + SECOND_DETAIL_KEY), TODAY, TODAY.plusDays(1)),
			service.getDetail(startsToday));
		assertEquals(endsToday, service.getDetail(endsToday).eventId());
	}

	// 숨겼거나, 아직 시작하지 않았거나, 끝난 이벤트는 배너에도 상세에도 보이지 않는지 확인한다.
	@Test
	void hidesOtherEvents() {
		List<Long> hidden = List.of(save(1, TODAY, TODAY, false),
			save(1, TODAY.plusDays(1), TODAY.plusDays(2), true),
			save(1, TODAY.minusDays(2), TODAY.minusDays(1), true));

		assertEquals(List.of(), service.getBanners());
		hidden.forEach(eventId -> assertEquals(EventErrorCode.NOT_FOUND,
			assertThrows(CustomException.class, () -> service.getDetail(eventId)).getErrorCode()));
	}

	private Long save(int displayOrder, LocalDate startDate, LocalDate endDate, boolean visible) {
		return save(displayOrder, startDate, endDate, visible, null);
	}

	private Long save(int displayOrder, LocalDate startDate, LocalDate endDate, boolean visible, Shop shop) {
		return events.save(Event.builder().title("오픈 이벤트").eventImageUrl(IMAGE_KEY).detailImageKeys(List.of(DETAIL_KEY, SECOND_DETAIL_KEY))
			.startDate(startDate).endDate(endDate).displayOrder(displayOrder).visible(visible).shop(shop).build()).getId();
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	// 샵 리뷰(ShopReview)가 예약을 참조하므로 예약과 견적, 디자인 엔티티도 함께 등록한다.
	@EntityScan(basePackageClasses = {Event.class, Shop.class, User.class, Reservation.class, Estimate.class,
		Design.class})
	@EnableJpaRepositories(basePackageClasses = {EventRepository.class, ShopRepository.class, UserRepository.class})
	@Import({EventService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {

		/** 한국 시각 12월 25일 0시. UTC로는 아직 24일이라, 한국 날짜로 판단하는지도 함께 확인한다. */
		@Bean
		Clock clock() {
			return Clock.fixed(Instant.parse("2026-12-24T15:00:00Z"), ClockConfig.SERVICE_ZONE);
		}

		@Bean
		CloudFrontImageUrlService cloudFrontImageUrlService() {
			return new CloudFrontImageUrlService(CDN);
		}
	}
}
