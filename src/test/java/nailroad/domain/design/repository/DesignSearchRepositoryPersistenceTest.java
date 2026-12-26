package nailroad.domain.design.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/** 디자인 검색 SQL을 실제 PostgreSQL에서 확인한다. 검색에 쓰는 컬럼만 가진 테이블을 별도 스키마에 만든다. */
class DesignSearchRepositoryPersistenceTest {

	private static final String SCHEMA = "design_search_test_" + UUID.randomUUID().toString().replace("-", "");
	private static SingleConnectionDataSource dataSource;
	private static DesignSearchRepository repository;

	// 항목 ID
	private static final long ONE_TONE = 1, FRENCH = 2, OVAL = 3, PINK = 4, KNIT = 5, CHERRY = 6;

	@BeforeAll
	static void createTables() {
		dataSource = new SingleConnectionDataSource(
			System.getenv("DB_URL"), System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"), true);
		JdbcTemplate jdbc = new JdbcTemplate(dataSource);
		jdbc.execute("CREATE SCHEMA " + SCHEMA);
		jdbc.execute("SET search_path TO " + SCHEMA);
		jdbc.execute("CREATE TABLE design (design_id BIGINT PRIMARY KEY, name VARCHAR(255), deleted_at TIMESTAMP,"
			+ " visible BOOLEAN NOT NULL DEFAULT TRUE)");
		jdbc.execute("CREATE TABLE filter_option (filter_option_id BIGINT PRIMARY KEY, label VARCHAR(50) NOT NULL,"
			+ " is_exposed BOOLEAN NOT NULL)");
		jdbc.execute("CREATE TABLE design_filter (design_id BIGINT NOT NULL, filter_option_id BIGINT NOT NULL)");
		jdbc.update("INSERT INTO filter_option VALUES (1, '원톤', TRUE), (2, '프렌치', TRUE), (3, '오벌', TRUE),"
			+ " (4, '핑크', TRUE), (5, '#니트네일', TRUE), (6, '#벚꽃네일', FALSE)");
		jdbc.update("INSERT INTO design VALUES (10, 'Pink one tone'), (20, '프렌치 오벌'), (30, '니트 원톤'),"
			+ " (40, '벚꽃 아트')");
		// 삭제하거나 숨긴 디자인은 어떤 검색에도 나오지 않아야 한다.
		jdbc.update("INSERT INTO design VALUES (50, '니트 프렌치', now(), TRUE), (60, '니트 원톤', NULL, FALSE)");
		jdbc.update("INSERT INTO design_filter VALUES (10, 1), (10, 3), (10, 4),"
			+ " (20, 2), (20, 3), (20, 5),"
			+ " (30, 1), (30, 4), (40, 2), (40, 6), (50, 2), (60, 1)");
		repository = new DesignSearchRepository(jdbc);
	}

	@AfterAll
	static void dropSchema() {
		new JdbcTemplate(dataSource).execute("DROP SCHEMA " + SCHEMA + " CASCADE");
		dataSource.destroy();
	}

	@Test
	void 필터가_없으면_최신순으로_모두_찾는다() {
		assertEquals(List.of(40L, 30L, 20L, 10L), search("", List.of()));
		assertEquals(4L, repository.countMatching("", List.of()));
	}

	@Test
	void 같은_종류_안에서는_하나라도_맞으면_된다() {
		assertEquals(List.of(40L, 30L, 20L, 10L), search("", List.of(Set.of(ONE_TONE, FRENCH))));
	}

	@Test
	void 종류끼리는_모두_맞아야_한다() {
		List<Set<Long>> filters = List.of(Set.of(ONE_TONE, FRENCH), Set.of(OVAL), Set.of(PINK));

		assertEquals(List.of(10L), search("", filters));
		assertEquals(1L, repository.countMatching("", filters));
	}

	@Test
	void 검색어는_디자인_이름과_노출_중인_항목_이름에서_찾는다() {
		assertEquals(List.of(30L, 20L), search("니트", List.of()));
		assertEquals(List.of(10L), search("PINK", List.of()));
		assertEquals(List.of(20L), search("#니트네일", List.of()));
		// 노출이 꺼진 항목 이름으로는 찾지 않는다.
		assertEquals(List.of(), search("#벚꽃네일", List.of()));
		assertEquals(List.of(40L), search("벚꽃", List.of()));
	}

	@Test
	void 검색어와_필터를_함께_쓰고_커서_이후만_찾는다() {
		assertEquals(List.of(30L, 10L), search("원톤", List.of(Set.of(PINK))));
		assertEquals(List.of(30L), search("니트", List.of(Set.of(PINK))));
		assertEquals(List.of(20L), repository.findMatchingIds(30L, 1, "", List.of(Set.of(KNIT, ONE_TONE))));
		assertEquals(List.of(), search("", List.of(Set.of(CHERRY), Set.of(OVAL))));
	}

	private List<Long> search(String keyword, List<Set<Long>> filters) {
		return repository.findMatchingIds(Long.MAX_VALUE, 20, keyword, filters);
	}
}
