package nailroad.domain.design.repository;

import java.util.Collection;
import java.util.List;
import nailroad.domain.design.entity.DesignFilter;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DesignFilterRepository extends JpaRepository<DesignFilter, Long> {

	@EntityGraph(attributePaths = "filterOption")
	List<DesignFilter> findByDesign_IdIn(Collection<Long> designIds);
}
