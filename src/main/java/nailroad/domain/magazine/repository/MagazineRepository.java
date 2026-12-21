package nailroad.domain.magazine.repository;

import java.util.List;
import nailroad.domain.magazine.entity.Magazine;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MagazineRepository extends JpaRepository<Magazine, Long> {

	List<Magazine> findAllByOrderByIdDesc();
}
