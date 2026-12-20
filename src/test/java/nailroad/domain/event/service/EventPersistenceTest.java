package nailroad.domain.event.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import nailroad.domain.event.dto.EventQueryResponse.Banner;
import nailroad.domain.event.entity.Event;
import nailroad.domain.event.repository.EventRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.global.config.ClockConfig;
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

	@AfterEach
	void cleanUp() {
		events.deleteAll();
	}

	// 배너는 노출 순서대로, 순서가 같으면 최근 등록순으로 보여주는지 확인한다.
	@Test
	void listsBannersInDisplayOrder() {
		Long last = save(2, TODAY, TODAY, true);
		Long olderFirst = save(1, TODAY, TODAY, true);
		Long newerFirst = save(1, TODAY, TODAY, true);

		String imageUrl = CDN + "/" + IMAGE_KEY;
		assertEquals(List.of(new Banner(newerFirst, imageUrl), new Banner(olderFirst, imageUrl),
			new Banner(last, imageUrl)), service.getBanners());
	}

	// 시작일과 종료일 당일에는 배너를 볼 수 있는지 확인한다.
	@Test
	void showsEventsWithinPeriod() {
		Long startsToday = save(1, TODAY, TODAY.plusDays(1), true);
		Long endsToday = save(2, TODAY.minusDays(1), TODAY, true);

		assertEquals(List.of(startsToday, endsToday), service.getBanners().stream().map(Banner::eventId).toList());
	}

	// 숨겼거나, 아직 시작하지 않았거나, 끝난 이벤트는 배너에 보이지 않는지 확인한다.
	@Test
	void hidesOtherEvents() {
		save(1, TODAY, TODAY, false);
		save(1, TODAY.plusDays(1), TODAY.plusDays(2), true);
		save(1, TODAY.minusDays(2), TODAY.minusDays(1), true);

		assertEquals(List.of(), service.getBanners());
	}

	private Long save(int displayOrder, LocalDate startDate, LocalDate endDate, boolean visible) {
		return events.save(Event.builder().title("오픈 이벤트").content("첫 예약 혜택").eventImageUrl(IMAGE_KEY)
			.startDate(startDate).endDate(endDate).displayOrder(displayOrder).visible(visible).build()).getId();
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackageClasses = Event.class)
	@EnableJpaRepositories(basePackageClasses = EventRepository.class)
	@Import(EventService.class)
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
