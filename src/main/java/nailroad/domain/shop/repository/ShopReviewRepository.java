package nailroad.domain.shop.repository;

import java.util.Collection;
import java.util.List;
import nailroad.domain.shop.entity.ShopReview;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShopReviewRepository extends JpaRepository<ShopReview, Long> {

	boolean existsByReservation_Id(Long reservationId);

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
}
