package nailroad.domain.design.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Repository
@RequiredArgsConstructor
public class DesignSearchRepository {
    private final JdbcTemplate jdbcTemplate;

    /**
     * 필터 조건에 맞는 디자인 ID를 최신순으로 찾는다.
     *
     * @param optionIdGroups 필터 종류별로 고른 항목 ID. 종류 안에서는 하나라도 붙어 있으면 되고, 종류끼리는 모두 맞아야 한다.
     */
    public List<Long> findMatchingIds(long cursor, int limit, String keyword, List<Set<Long>> optionIdGroups) {
        StringBuilder sql = new StringBuilder("SELECT d.design_id FROM design d WHERE d.visible AND d.deleted_at IS NULL AND d.design_id < ?");
        List<Object> parameters = new ArrayList<>();
        parameters.add(cursor);
        appendFilters(sql, parameters, keyword, optionIdGroups);
        sql.append(" ORDER BY d.design_id DESC LIMIT ?");
        parameters.add(limit);
        return jdbcTemplate.query(connection -> prepare(connection, sql.toString(), parameters),
                (result, row) -> result.getLong(1));
    }

    public long countMatching(String keyword, List<Set<Long>> optionIdGroups) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM design d WHERE d.visible AND d.deleted_at IS NULL");
        List<Object> parameters = new ArrayList<>();
        appendFilters(sql, parameters, keyword, optionIdGroups);
        return jdbcTemplate.query(connection -> prepare(connection, sql.toString(), parameters), result -> {
            result.next();
            return result.getLong(1);
        });
    }

    private void appendFilters(StringBuilder sql, List<Object> parameters, String keyword,
                               List<Set<Long>> optionIdGroups) {
        for (Set<Long> optionIds : optionIdGroups) {
            sql.append(" AND EXISTS (SELECT 1 FROM design_filter df WHERE df.design_id = d.design_id")
                    .append(" AND df.filter_option_id = ANY(?))");
            parameters.add(optionIds.toArray(Long[]::new));
        }
        if (!keyword.isEmpty()) {
            // 디자인 이름이나 붙어 있는 필터 항목 이름(#니트네일 등)에 검색어가 들어 있으면 찾는다.
            sql.append(" AND (POSITION(? IN UPPER(d.name)) > 0 OR EXISTS (")
                    .append("SELECT 1 FROM design_filter df JOIN filter_option fo")
                    .append(" ON fo.filter_option_id = df.filter_option_id")
                    .append(" WHERE df.design_id = d.design_id AND fo.is_exposed")
                    .append(" AND POSITION(? IN UPPER(fo.label)) > 0))");
            parameters.add(keyword);
            parameters.add(keyword);
        }
    }

    private PreparedStatement prepare(java.sql.Connection connection, String sql,
                                      List<Object> parameters) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        for (int index = 0; index < parameters.size(); index++) {
            Object parameter = parameters.get(index);
            if (parameter instanceof Long[] ids) {
                statement.setArray(index + 1, connection.createArrayOf("bigint", ids));
            } else {
                statement.setObject(index + 1, parameter);
            }
        }
        return statement;
    }
}
