package nailroad.domain.design.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import nailroad.domain.design.entity.FilterOption;
import nailroad.domain.design.entity.FilterRule;
import nailroad.domain.design.enums.FilterType;
import nailroad.domain.design.enums.HashtagGroup;
import nailroad.global.config.JpaAuditingConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/** 필터 항목 마이그레이션을 실제 PostgreSQL에서 확인한다: 엔티티가 만든 테이블에 그대로 들어가고, 다시 실행해도 같은 결과인지. */
@SpringJUnitConfig(FilterOptionSeedPersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class FilterOptionSeedPersistenceTest {

	private static final String MIGRATION = "scripts/migrations/2026-12-19_design_filter_option.sql";

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "filter_option_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Value("${spring.jpa.properties.hibernate.default_schema}")
	private String schema;
	@Autowired
	private DataSource dataSource;
	@Autowired
	private FilterOptionRepository filterOptionRepository;
	@Autowired
	private FilterRuleRepository filterRuleRepository;

	@BeforeEach
	void runMigrationTwice() throws SQLException {
		runMigration();
		runMigration();
	}

	@Test
	void 종류별_노출_항목_수가_분류_기준과_같다() {
		Map<FilterType, Long> counts = filterOptionRepository.findByExposedTrueOrderByFilterTypeAscSortOrderAsc()
			.stream()
			.collect(Collectors.groupingBy(FilterOption::getFilterType, Collectors.counting()));

		assertEquals(9L, counts.get(FilterType.STYLE));
		assertEquals(11L, counts.get(FilterType.SHAPE));
		assertEquals(19L, counts.get(FilterType.COLOR));
		assertEquals(41L, counts.get(FilterType.HASHTAG));
	}

	@Test
	void 해시태그는_모두_구분이_있고_다른_종류는_구분이_없다() {
		for (FilterOption option : filterOptionRepository.findAll()) {
			assertEquals(option.getFilterType() == FilterType.HASHTAG, option.getHashtagGroup() != null,
				option.getCode());
		}
	}

	@Test
	void 지난_시즌_태그는_보관만_하고_제외_항목은_만들지_않는다() {
		FilterOption cherryBlossom = filterOptionRepository
			.findByFilterTypeAndCode(FilterType.HASHTAG, "CHERRY_BLOSSOM_NAIL").orElseThrow();
		assertFalse(cherryBlossom.isExposed());
		assertEquals(HashtagGroup.SEASON, cherryBlossom.getHashtagGroup());

		assertTrue(filterOptionRepository.findByFilterTypeAndCode(FilterType.HASHTAG, "AURORA_NAIL").isEmpty());
		assertTrue(filterOptionRepository.findByFilterTypeAndCode(FilterType.HASHTAG, "MARBLE_NAIL").isEmpty());
		assertTrue(filterOptionRepository.findByFilterTypeAndCode(FilterType.STYLE, "DOT").isEmpty());
		assertTrue(filterOptionRepository.findByFilterTypeAndCode(FilterType.STYLE, "MARBLE").isPresent());
		assertTrue(filterOptionRepository.findByFilterTypeAndCode(FilterType.COLOR, "MIXED").isPresent());
	}

	@Test
	void 판정_기준은_정렬_순서대로_한_번씩_들어간다() {
		List<FilterRule> rules = filterRuleRepository.findAllByOrderBySortOrderAsc();

		assertEquals(39, rules.size());
		assertEquals("스타일 분류 기준", rules.get(0).getTitle());
		assertEquals("#크리스마스네일 · #겨울네일", rules.get(rules.size() - 1).getTitle());
	}

	private void runMigration() throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			try (Statement statement = connection.createStatement()) {
				statement.execute("SET search_path TO " + schema);
			}
			ScriptUtils.executeSqlScript(connection,
				new EncodedResource(new FileSystemResource(MIGRATION), StandardCharsets.UTF_8));
			try (Statement statement = connection.createStatement()) {
				statement.execute("RESET search_path");
			}
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@EntityScan(basePackages = "nailroad.domain")
	@EnableJpaRepositories(basePackageClasses = FilterOptionRepository.class)
	@Import(JpaAuditingConfig.class)
	static class PersistenceConfig {
	}
}
