package nailroad.domain.shop.repository;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.enums.ShopStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShopRepository extends JpaRepository<Shop, Long> {

	String LIST_COLUMNS = """
		s.shop_id AS "shopId", s.shop_name AS "shopName", s.shop_address AS "shopAddress",
		s.latitude, s.longitude, s.status, s.shop_image AS "imageKeys",
		""";
	String LATEST_LIST_COLUMNS = LIST_COLUMNS + """
		CAST(NULL AS double precision) AS "averageRating", CAST(0 AS bigint) AS "reviewCount"
		""";
	String NOT_DELETED = "AND s.deleted_at IS NULL\n";
	String PUBLIC_SHOPS_WITH_DELETED = """
		FROM shop s
		WHERE s.approval_status = 'APPROVED'
		  AND jsonb_typeof(s.business_hour) = 'object'
		  AND s.business_hour <> CAST('{}' AS jsonb)
		  AND cardinality(s.shop_image) > 0
		""";
	String PUBLIC_SHOPS = PUBLIC_SHOPS_WITH_DELETED + NOT_DELETED;
	/** 견적 요청을 받을 수 있는 샵. 영업 중이고, 사장님 샵 조회의 등록 단계(가격, 디자인, 디자이너)를 모두 마친 공개 샵이다. */
	String ESTIMATE_SHOPS = PUBLIC_SHOPS + """
		AND s.status = 'OPERATING'
		AND EXISTS (SELECT 1 FROM shop_price p WHERE p.shop_id = s.shop_id)
		AND EXISTS (SELECT 1 FROM design d WHERE d.shop_id = s.shop_id AND d.deleted_at IS NULL)
		AND EXISTS (SELECT 1 FROM designer g WHERE g.shop_id = s.shop_id)
		""";
	String SHOP_NAME_FILTER = "AND (:namePattern = '%' OR s.shop_name ILIKE :namePattern ESCAPE '!')\n";
	String STATUS_FILTER = "AND (CAST(:status AS varchar) IS NULL OR s.status = :status)\n";
	String MAP_BOUNDS_FILTER = """
		AND s.latitude BETWEEN :south AND :north
		AND s.longitude BETWEEN :west AND :east
		""";
	String LATEST_PAGE = """
		AND s.shop_id <= :maxShopId
		ORDER BY s.shop_id DESC
		""";

	Optional<Shop> findByIdAndDeletedAtIsNull(Long id);

	boolean existsByIdAndDeletedAtIsNull(Long id);

	boolean existsByUser_IdAndShopNameAndShopAddressAndApprovalStatusInAndDeletedAtIsNull(
		Long userId, String shopName, String shopAddress, Collection<ShopApprovalStatus> statuses);

	boolean existsByUser_IdAndApprovalStatusNotAndDeletedAtIsNull(Long userId, ShopApprovalStatus approvalStatus);

	Optional<Shop> findFirstByUser_IdAndDeletedAtIsNullOrderByIdDesc(Long userId);

	List<Shop> findAllByDeletedAtIsNullOrderByIdDesc();

	List<Shop> findAllByApprovalStatusAndDeletedAtIsNullOrderByIdDesc(ShopApprovalStatus approvalStatus);

	/** 같은 샵을 동시에 심사하거나 삭제해도 한쪽만 반영되게 잠그고 조회한다. 삭제한 샵은 빠진다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT shop FROM Shop shop WHERE shop.id = :id AND shop.deletedAt IS NULL")
	Optional<Shop> findByIdForUpdate(@Param("id") Long id);

	/** 사장님 개인 휴대폰 번호는 엔티티에서 수정할 수 없는 컬럼이라 쿼리로 직접 지운다. */
	@Modifying
	@Query("UPDATE Shop shop SET shop.shopOwnerPhone = NULL WHERE shop.user.id = :userId")
	void clearOwnerPhoneByUserId(@Param("userId") Long userId);

	@Query(value = "SELECT " + LATEST_LIST_COLUMNS + PUBLIC_SHOPS + SHOP_NAME_FILTER + STATUS_FILTER + LATEST_PAGE,
		nativeQuery = true)
	Slice<ListRow> findPublicShops(@Param("maxShopId") long maxShopId,
		@Param("namePattern") String namePattern, @Param("status") String status, Pageable pageable);

	@Query(value = "SELECT " + LATEST_LIST_COLUMNS + PUBLIC_SHOPS + SHOP_NAME_FILTER + STATUS_FILTER + MAP_BOUNDS_FILTER
		+ LATEST_PAGE, nativeQuery = true)
	Slice<ListRow> findLatestPublicMapShops(@Param("maxShopId") long maxShopId,
		@Param("namePattern") String namePattern, @Param("status") String status,
		@Param("south") BigDecimal south, @Param("north") BigDecimal north,
		@Param("west") BigDecimal west, @Param("east") BigDecimal east, Pageable pageable);

	/** 삭제 여부와 영업 상태는 마지막에 거른다. 커서 샵이 삭제되거나 상태가 바뀌어도 정렬 기준으로 남아 다음 페이지를 이어서 조회할 수 있다. */
	@Query(value = """
		WITH candidates AS (
			SELECT s.shop_id, s.latitude, s.longitude
		""" + PUBLIC_SHOPS_WITH_DELETED + SHOP_NAME_FILTER + MAP_BOUNDS_FILTER + """
		), review_stats AS (
			SELECT r.shop_id, AVG(r.rating) AS average_rating, COUNT(*) AS review_count
			FROM candidates c JOIN shop_review r ON r.shop_id = c.shop_id
			WHERE :sort IN ('RATING', 'REVIEW_COUNT')
			GROUP BY r.shop_id
		), scored AS (
			SELECT c.shop_id, a.average_rating, COALESCE(a.review_count, 0) AS review_count,
				-- 구면 거리의 코사인 값이 클수록 지도 중심에 가깝습니다.
				CASE :sort WHEN 'DISTANCE' THEN
					SIN(RADIANS(c.latitude)) * SIN(RADIANS((:south + :north) / 2.0))
					+ COS(RADIANS(c.latitude)) * COS(RADIANS((:south + :north) / 2.0))
					  * COS(RADIANS(c.longitude - (:west + :east) / 2.0))
				WHEN 'RATING' THEN a.average_rating
				END AS sort_score
			FROM candidates c LEFT JOIN review_stats a ON a.shop_id = c.shop_id
		)
		SELECT
		""" + LIST_COLUMNS + """
			p.average_rating AS "averageRating", p.review_count AS "reviewCount"
		FROM scored p JOIN shop s ON s.shop_id = p.shop_id
		LEFT JOIN scored anchor ON anchor.shop_id = :cursorShopId
		WHERE (:cursorShopId = 0
		   OR (anchor.shop_id IS NOT NULL AND CASE WHEN :sort = 'REVIEW_COUNT'
				THEN (p.review_count, p.shop_id) < (anchor.review_count, anchor.shop_id)
				ELSE (p.sort_score, p.shop_id) < (anchor.sort_score, anchor.shop_id)
					OR (p.sort_score IS NULL AND (anchor.sort_score IS NOT NULL OR p.shop_id < anchor.shop_id))
			END))
		""" + NOT_DELETED + STATUS_FILTER + """
		ORDER BY p.sort_score DESC NULLS LAST,
			CASE WHEN :sort = 'REVIEW_COUNT' THEN p.review_count END DESC, p.shop_id DESC
		""", nativeQuery = true)
	Slice<ListRow> findPublicMapShops(@Param("namePattern") String namePattern, @Param("status") String status,
		@Param("sort") String sort,
		@Param("south") BigDecimal south, @Param("north") BigDecimal north,
		@Param("west") BigDecimal west, @Param("east") BigDecimal east,
		@Param("cursorShopId") long cursorShopId, Pageable pageable);

	@Query(value = "SELECT s.* " + PUBLIC_SHOPS + "AND s.shop_id = :shopId", nativeQuery = true)
	Optional<Shop> findPublicShop(@Param("shopId") Long shopId);

	@Query(value = "SELECT s.* " + ESTIMATE_SHOPS + "AND s.shop_id = :shopId", nativeQuery = true)
	Optional<Shop> findEstimateShop(@Param("shopId") Long shopId);

	/** 위도 1도의 거리(km). 실제(약 111.32)보다 조금 작게 잡아 사각형이 반경보다 작아지지 않게 한다. */
	double KM_PER_DEGREE = 111.0;

	/** 선택 위치를 중심으로 반경을 덮는 위경도 사각형을 만들어 여러 샵 견적 후보를 조회한다. */
	default List<Shop> findEstimateCandidatesInRadius(Long userId, BigDecimal latitude, BigDecimal longitude,
			double radiusKm) {
		double lat = latitude.doubleValue();
		double latDelta = radiusKm / KM_PER_DEGREE;
		double lngDelta = radiusKm / (KM_PER_DEGREE * Math.cos(Math.toRadians(lat)));
		return findEstimateCandidates(userId, latitude, longitude, radiusKm,
			BigDecimal.valueOf(lat - latDelta), BigDecimal.valueOf(lat + latDelta),
			longitude.subtract(BigDecimal.valueOf(lngDelta)), longitude.add(BigDecimal.valueOf(lngDelta)));
	}

	/**
	 * 여러 샵 견적 요청의 후보 샵. 견적 요청을 받을 수 있고, 반경 안에 있는 샵(본인 샵 제외).
	 * 위경도 사각형으로 먼저 좁힌 뒤 구면 거리로 정확히 거른다. 영업시간 비교는 서비스에서 한다.
	 */
	@Query(value = "SELECT s.* " + ESTIMATE_SHOPS + """
		AND s.user_id <> :userId
		AND s.latitude BETWEEN :south AND :north
		AND s.longitude BETWEEN :west AND :east
		AND 6371 * ACOS(LEAST(1.0,
			SIN(RADIANS(s.latitude)) * SIN(RADIANS(:latitude))
			+ COS(RADIANS(s.latitude)) * COS(RADIANS(:latitude)) * COS(RADIANS(s.longitude - :longitude))
		)) <= :radiusKm
		""", nativeQuery = true)
	List<Shop> findEstimateCandidates(@Param("userId") Long userId,
		@Param("latitude") BigDecimal latitude, @Param("longitude") BigDecimal longitude,
		@Param("radiusKm") double radiusKm,
		@Param("south") BigDecimal south, @Param("north") BigDecimal north,
		@Param("west") BigDecimal west, @Param("east") BigDecimal east);

	interface ListRow {
		Long getShopId();
		String getShopName();
		String getShopAddress();
		BigDecimal getLatitude();
		BigDecimal getLongitude();
		ShopStatus getStatus();
		String[] getImageKeys();
		Double getAverageRating();
		long getReviewCount();
	}
}
