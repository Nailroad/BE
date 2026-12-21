package nailroad.domain.design.repository;

import java.util.List;
import nailroad.domain.design.entity.FilterRule;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FilterRuleRepository extends JpaRepository<FilterRule, Long> {

	List<FilterRule> findAllByOrderBySortOrderAsc();
}
