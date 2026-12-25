package nailroad.domain.user.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.entity.FilterOption;
import nailroad.domain.design.enums.FilterType;
import nailroad.domain.design.repository.FilterOptionRepository;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

import static org.junit.jupiter.api.Assertions.*;

@SpringJUnitConfig(UserPreferencePersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class UserPreferencePersistenceTest {

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "user_preference_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private UserPreferenceService service;
	@Autowired
	private UserRepository users;
	@Autowired
	private FilterOptionRepository filterOptions;

	@BeforeEach
	void setUp() {
		filterOptions.saveAll(List.of(option(FilterType.HASHTAG, "SOFT_NAIL", true),
			option(FilterType.HASHTAG, "KNIT_NAIL", true), option(FilterType.HASHTAG, "CHRISTMAS_NAIL", false),
			option(FilterType.STYLE, "FRENCH", true)));
	}

	@AfterEach
	void cleanUp() {
		users.deleteAll();
		filterOptions.deleteAll();
	}

	// 취향 해시태그를 중복 없이 보낸 순서대로 저장하고, 다시 보내면 새 목록으로 바꾸는지 확인한다.
	@Test
	void replacesPreferredTagsWithoutDuplicates() {
		User user = user();

		service.changePreferredTags(user.getId(), List.of("SOFT_NAIL", "KNIT_NAIL", "SOFT_NAIL"));
		assertEquals(List.of("SOFT_NAIL", "KNIT_NAIL"), preferredTagNames(user));

		service.changePreferredTags(user.getId(), List.of("KNIT_NAIL"));
		assertEquals(List.of("KNIT_NAIL"), preferredTagNames(user));
	}

	// 취향 사진은 고정이라 시즌이 지나 노출이 꺼진 해시태그도 올 수 있으므로, 거절하지 않고 저장하는지 확인한다.
	@Test
	void savesHiddenTag() {
		User user = user();

		service.changePreferredTags(user.getId(), List.of("SOFT_NAIL", "CHRISTMAS_NAIL"));

		assertEquals(List.of("SOFT_NAIL", "CHRISTMAS_NAIL"), preferredTagNames(user));
	}

	// 없는 코드나 해시태그가 아닌 코드가 섞여 있으면 저장하지 않고 거절하는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {"NOPE_NAIL", "FRENCH"})
	void rejectsUnsupportedTag(String tagName) {
		User user = user();

		CustomException exception = assertThrows(CustomException.class,
			() -> service.changePreferredTags(user.getId(), List.of("SOFT_NAIL", tagName)));

		assertEquals(DesignErrorCode.INVALID_FILTER, exception.getErrorCode());
		assertNull(preferredTagNames(user));
	}

	// 탈퇴한 사용자의 취향은 저장하지 않는지 확인한다.
	@Test
	void rejectsWithdrawnUser() {
		User user = user();
		user.withdraw(LocalDateTime.now());
		users.saveAndFlush(user);

		CustomException exception = assertThrows(CustomException.class,
			() -> service.changePreferredTags(user.getId(), List.of("SOFT_NAIL")));

		assertEquals(AuthErrorCode.USER_NOT_FOUND, exception.getErrorCode());
		assertNull(preferredTagNames(user));
	}

	private List<String> preferredTagNames(User user) {
		return users.findById(user.getId()).orElseThrow().getPreferredTagNames();
	}

	private FilterOption option(FilterType type, String code, boolean exposed) {
		return FilterOption.builder().filterType(type).code(code).label(code).exposed(exposed).sortOrder(1).build();
	}

	private User user() {
		return users.saveAndFlush(User.builder().authProvider(AuthProvider.KAKAO).providerUserId("customer").build());
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackageClasses = {User.class, FilterOption.class, Shop.class, Reservation.class,
		Estimate.class})
	@EnableJpaRepositories(basePackageClasses = {UserRepository.class, FilterOptionRepository.class})
	@Import({UserPreferenceService.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
