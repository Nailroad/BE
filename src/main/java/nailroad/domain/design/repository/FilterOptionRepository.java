package nailroad.domain.design.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import nailroad.domain.design.entity.FilterOption;
import nailroad.domain.design.enums.FilterType;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FilterOptionRepository extends JpaRepository<FilterOption, Long> {

	List<FilterOption> findByExposedTrueOrderByFilterTypeAscSortOrderAsc();

	Optional<FilterOption> findByFilterTypeAndCode(FilterType filterType, String code);

	long countByFilterTypeAndCodeIn(FilterType filterType, Collection<String> codes);
}
