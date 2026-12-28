package nailroad.domain.shop.repository;

import java.util.List;
import nailroad.domain.shop.entity.ShopLike;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShopLikeRepository extends JpaRepository<ShopLike, Long> {

	boolean existsByUser_IdAndShop_Id(Long userId, Long shopId);

	long countByShop_Id(Long shopId);

	@Modifying
	@Query("DELETE FROM ShopLike shopLike WHERE shopLike.user.id = :userId AND shopLike.shop.id = :shopId")
	void deleteByUserIdAndShopId(@Param("userId") Long userId, @Param("shopId") Long shopId);

	@Modifying
	@Query("DELETE FROM ShopLike shopLike WHERE shopLike.user.id = :userId")
	void deleteAllByUserId(@Param("userId") Long userId);

	@Query("""
		SELECT shopLike.shop.id
		FROM ShopLike shopLike
		WHERE shopLike.user.id = :userId AND shopLike.shop.id IN :shopIds
		""")
	List<Long> findLikedShopIds(@Param("userId") Long userId, @Param("shopIds") List<Long> shopIds);

	/** 회원이 찜한 승인된 샵을, 커서보다 작은 찜 ID부터 최근에 찜한 순으로 조회한다. */
	@Query("""
		SELECT shopLike FROM ShopLike shopLike
		JOIN FETCH shopLike.shop shop
		WHERE shopLike.user.id = :userId
		  AND shop.approvalStatus = nailroad.domain.shop.enums.ShopApprovalStatus.APPROVED
		  AND shop.deletedAt IS NULL
		  AND shopLike.id < :maxExclusiveId
		ORDER BY shopLike.id DESC
		""")
	Slice<ShopLike> findMyLikes(@Param("userId") Long userId, @Param("maxExclusiveId") long maxExclusiveId,
		Pageable pageable);

	@Query("""
		SELECT COUNT(shopLike) FROM ShopLike shopLike
		WHERE shopLike.user.id = :userId
		  AND shopLike.shop.approvalStatus = nailroad.domain.shop.enums.ShopApprovalStatus.APPROVED
		  AND shopLike.shop.deletedAt IS NULL
		""")
	long countMyLikes(@Param("userId") Long userId);
}
