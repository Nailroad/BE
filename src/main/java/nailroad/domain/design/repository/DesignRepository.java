package nailroad.domain.design.repository;

import nailroad.domain.design.entity.Design;
import nailroad.domain.shop.repository.ShopRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DesignRepository extends JpaRepository<Design, Long> {
    /** 고객에게 보여줄 수 있는 디자인. 삭제하거나 숨긴 디자인은 찾지 않는다. */
    @EntityGraph(attributePaths = "shop")
    Optional<Design> findByIdAndVisibleTrueAndDeletedAtIsNull(Long id);

    @EntityGraph(attributePaths = "shop")
    List<Design> findByIdIn(Collection<Long> ids);

    boolean existsByShop_IdAndDeletedAtIsNull(Long shopId);

    List<Design> findByShop_IdAndDeletedAtIsNullOrderBySortOrderAscIdAsc(Long shopId);

    /** 고객에게 보여줄 이 샵의 디자인 ID를 사장님이 정한 순서대로 조회한다. 삭제하거나 숨긴 디자인은 뺀다. */
    @Query("""
        SELECT design.id FROM Design design
        WHERE design.shop.id = :shopId AND design.visible = TRUE AND design.deletedAt IS NULL
        ORDER BY design.sortOrder, design.id
        """)
    List<Long> findVisibleIdsByShopId(@Param("shopId") Long shopId);

    /** 샵을 삭제할 때 그 샵의 디자인도 모두 삭제한다. 먼저 삭제한 디자인의 삭제 시각은 바꾸지 않는다. */
    @Modifying
    @Query("""
        UPDATE Design design SET design.deletedAt = :deletedAt
        WHERE design.shop.id = :shopId AND design.deletedAt IS NULL
        """)
    void deleteAllByShopId(@Param("shopId") Long shopId, @Param("deletedAt") LocalDateTime deletedAt);

    Optional<Design> findByIdAndShop_IdAndDeletedAtIsNull(Long id, Long shopId);

    @Query("SELECT design.shop.id FROM Design design WHERE design.id = :id")
    Optional<Long> findShopIdById(@Param("id") Long id);

    /** 관리자 AI 검수 목록. 검수 대기 또는 완료 디자인을 커서보다 작은 ID부터 최신순으로 조회한다. */
    @EntityGraph(attributePaths = "shop")
    @Query("""
        SELECT design FROM Design design
        WHERE design.deletedAt IS NULL AND design.id < :cursor
          AND ((:reviewed = TRUE AND design.reviewedAt IS NOT NULL)
            OR (:reviewed = FALSE AND design.reviewedAt IS NULL))
        ORDER BY design.id DESC
        """)
    Slice<Design> findReviewPage(@Param("reviewed") boolean reviewed, @Param("cursor") long cursor, Pageable pageable);

    long countByReviewedAtIsNullAndDeletedAtIsNull();

    long countByReviewedAtIsNotNullAndDeletedAtIsNull();

    /** 디자인이 있는 샵마다 삭제하지 않은 디자인 수를 센다. 숨긴 디자인도 포함한다. */
    @Query("""
        SELECT design.shop.id AS shopId, COUNT(design) AS designCount FROM Design design
        WHERE design.deletedAt IS NULL
        GROUP BY design.shop.id
        """)
    List<ShopDesignCount> countByShop();

    interface ShopDesignCount {
        Long getShopId();

        long getDesignCount();
    }

    /** 이 샵에서 가장 뒤에 있는 디자인의 순서. 디자인이 없으면 0이다. */
    @Query("SELECT COALESCE(MAX(design.sortOrder), 0) FROM Design design WHERE design.shop.id = :shopId")
    int findMaxSortOrder(@Param("shopId") Long shopId);

    /**
     * 공개된 샵의 디자인마다 취향 해시태그와 겹치는 해시태그 수를 세어, 많은 순, 같으면 최신 디자인 순으로 조회한다.
     * 삭제하거나 숨긴 디자인은 빼고, 노출이 꺼진 해시태그는 세지 않는다. (겹친 개수, 디자인 ID)가 커서보다 뒤인 디자인부터 가져오며, 첫 페이지는 커서에 최댓값을 넣는다.
     */
    @Query(value = """
        SELECT d.design_id AS "designId", COUNT(*) AS "matchCount"
        FROM design d
        JOIN design_filter df ON df.design_id = d.design_id
        JOIN filter_option fo ON fo.filter_option_id = df.filter_option_id
        WHERE d.visible AND d.deleted_at IS NULL AND fo.filter_type = 'HASHTAG' AND fo.is_exposed AND fo.code IN (:hashtagCodes)
          AND d.shop_id IN (SELECT s.shop_id
        """ + ShopRepository.PUBLIC_SHOPS + """
        )
        GROUP BY d.design_id
        HAVING (COUNT(*), d.design_id) < (:matchCount, :designId)
        ORDER BY "matchCount" DESC, "designId" DESC
        """, nativeQuery = true)
    Slice<RecommendationRow> findRecommendations(@Param("hashtagCodes") Collection<String> hashtagCodes,
                                                 @Param("matchCount") int matchCount,
                                                 @Param("designId") long designId, Pageable pageable);

    interface RecommendationRow {
        Long getDesignId();

        Long getMatchCount();
    }
}
