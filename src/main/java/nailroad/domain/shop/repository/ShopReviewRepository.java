package nailroad.domain.shop.repository;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import nailroad.domain.shop.entity.ShopReview;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShopReviewRepository extends JpaRepository<ShopReview, Long> {

	boolean existsByReservation_Id(Long reservationId);

	/** 예약들 중 리뷰를 쓴 예약의 ID를 조회한다. */
	@Query("SELECT review.reservation.id FROM ShopReview review WHERE review.reservation.id IN :reservationIds")
	Set<Long> findReviewedReservationIds(@Param("reservationIds") Collection<Long> reservationIds);

	@Query("""
		SELECT review.shop.id AS shopId, AVG(review.rating) AS averageRating, COUNT(review) AS reviewCount
		FROM ShopReview review
		WHERE review.shop.id IN :shopIds
		GROUP BY review.shop.id
		""")
	List<Summary> summarizeByShopIds(@Param("shopIds") Collection<Long> shopIds);

	interface Summary {
		Long getShopId();

		Double getAverageRating();

		long getReviewCount();
	}

	@Query("""
		SELECT review.rating AS rating, COUNT(review) AS reviewCount
		FROM ShopReview review
		WHERE review.shop.id = :shopId
		GROUP BY review.rating
		""")
	List<RatingCount> countByRating(@Param("shopId") Long shopId);

	interface RatingCount {
		Float getRating();

		long getReviewCount();
	}

	/** 샵 리뷰를 최신순(ID 내림차순)으로, cursor보다 작은 ID부터 한 페이지 가져온다. */
	@Query("""
		SELECT review
		FROM ShopReview review
		WHERE review.shop.id = :shopId AND review.id < :cursor
		ORDER BY review.id DESC
		""")
	Slice<ShopReview> findPage(@Param("shopId") Long shopId, @Param("cursor") long cursor, Pageable pageable);
}
