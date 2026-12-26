package nailroad.domain.design.repository;

import nailroad.domain.design.entity.DesignLike;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.List;

public interface DesignLikeRepository extends JpaRepository<DesignLike, Long> {
    boolean existsByUser_IdAndDesign_Id(Long userId, Long designId);

    long countByDesign_Id(Long designId);

    @Query("""
        SELECT designLike.design.id FROM DesignLike designLike
        WHERE designLike.user.id = :userId AND designLike.design.id IN :designIds
        """)
    List<Long> findLikedDesignIds(@Param("userId") Long userId, @Param("designIds") Collection<Long> designIds);

    @Modifying
    @Query("DELETE FROM DesignLike designLike WHERE designLike.user.id = :userId AND designLike.design.id = :designId")
    void deleteByUserIdAndDesignId(@Param("userId") Long userId, @Param("designId") Long designId);

    @Modifying
    @Query("DELETE FROM DesignLike designLike WHERE designLike.user.id = :userId")
    void deleteAllByUserId(@Param("userId") Long userId);

    /** 회원이 찜한 디자인 중 승인된 샵의 삭제하거나 숨기지 않은 디자인을, 커서보다 작은 찜 ID부터 최근에 찜한 순으로 조회한다. */
    @Query("""
        SELECT designLike FROM DesignLike designLike
        JOIN FETCH designLike.design design
        WHERE designLike.user.id = :userId
          AND design.visible = TRUE
          AND design.deletedAt IS NULL
          AND design.shop.approvalStatus = nailroad.domain.shop.enums.ShopApprovalStatus.APPROVED
          AND designLike.id < :maxExclusiveId
        ORDER BY designLike.id DESC
        """)
    Slice<DesignLike> findMyLikes(@Param("userId") Long userId, @Param("maxExclusiveId") long maxExclusiveId,
        Pageable pageable);

    @Query("""
        SELECT COUNT(designLike) FROM DesignLike designLike
        WHERE designLike.user.id = :userId
          AND designLike.design.visible = TRUE
          AND designLike.design.deletedAt IS NULL
          AND designLike.design.shop.approvalStatus = nailroad.domain.shop.enums.ShopApprovalStatus.APPROVED
        """)
    long countMyLikes(@Param("userId") Long userId);
}
