package nailroad.domain.terms.repository;

import java.util.List;
import nailroad.domain.terms.entity.Terms;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TermsRepository extends JpaRepository<Terms, Long> {
	List<Terms> findAllByOrderByIdAsc();
}
