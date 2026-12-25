package nailroad.domain.design.repository;

import nailroad.domain.design.entity.Design;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DesignRepository extends JpaRepository<Design, Long> {
    /** 고객에게 보여줄 수 있는 디자인. 사장님이 삭제한 디자인은 찾지 않는다. */
    @EntityGraph(attributePaths = "shop")
    Optional<Design> findByIdAndDeletedAtIsNull(Long id);

    @EntityGraph(attributePaths = "shop")
    List<Design> findByIdIn(Collection<Long> ids);

    boolean existsByShop_IdAndDeletedAtIsNull(Long shopId);

    List<Design> findByShop_IdAndDeletedAtIsNullOrderBySortOrderAscIdAsc(Long shopId);

    Optional<Design> findByIdAndShop_IdAndDeletedAtIsNull(Long id, Long shopId);

    /** 이 샵에서 가장 뒤에 있는 디자인의 순서. 디자인이 없으면 0이다. */
    @Query("SELECT COALESCE(MAX(design.sortOrder), 0) FROM Design design WHERE design.shop.id = :shopId")
    int findMaxSortOrder(@Param("shopId") Long shopId);
}
