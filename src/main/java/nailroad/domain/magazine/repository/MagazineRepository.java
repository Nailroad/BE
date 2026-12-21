package nailroad.domain.magazine.repository;

import java.util.List;
import java.util.Optional;
import nailroad.domain.magazine.entity.Magazine;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MagazineRepository extends JpaRepository<Magazine, Long> {

	List<Magazine> findAllByOrderByIdDesc();

	/** 공개된 매거진 중 cursor보다 먼저 등록한 것을 최신순으로 한 페이지 조회한다. */
	Slice<Magazine> findByVisibleTrueAndIdLessThanOrderByIdDesc(long cursor, Pageable pageable);

	Optional<Magazine> findByIdAndVisibleTrue(Long id);
}
