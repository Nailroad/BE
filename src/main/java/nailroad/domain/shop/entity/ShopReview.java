package nailroad.domain.shop.entity;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.List;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.user.entity.User;
import nailroad.global.common.BaseCreatedEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(
	name = "shop_review",
	indexes = @Index(name = "idx_shop_review_shop_id", columnList = "shop_id"),
	uniqueConstraints = @UniqueConstraint(name = "uk_shop_review_reservation_id", columnNames = "reservation_id")
)
// 작성 시각이 없던 기존 리뷰가 있어 비어 있을 수 있게 둔다. 마이그레이션에서 기존 행을 채운다.
@AttributeOverride(name = "createdAt", column = @Column(name = "created_at", updatable = false))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ShopReview extends BaseCreatedEntity {

	public static final int MIN_RATING = 1;
	public static final int MAX_RATING = 5;
	public static final int MAX_CONTENT_LENGTH = 100;
	public static final int MAX_IMAGES = 5;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "shopreview_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "shop_id", nullable = false)
	private Shop shop;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	/** 리뷰를 쓴 예약. 예약 하나에 리뷰 하나만 쓸 수 있다. 예약과 연결하기 전의 기존 리뷰는 비어 있다. */
	@OneToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "reservation_id", foreignKey = @ForeignKey(name = "fk_shop_review_reservation_id"))
	private Reservation reservation;

	@Column(name = "content", length = MAX_CONTENT_LENGTH)
	private String content;

	@Column(name = "rating", nullable = false)
	private Float rating;

	/** 리뷰 사진 S3 키 (최대 5장, 고객이 올린 순서) */
	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "review_images", length = 1024)
	private List<String> reviewImages;

	@Builder
	public ShopReview(Shop shop, User user, Reservation reservation, String content, Float rating,
			List<String> reviewImages) {
		this.shop = shop;
		this.user = user;
		this.reservation = reservation;
		this.content = content;
		this.rating = rating;
		this.reviewImages = reviewImages == null ? List.of() : List.copyOf(reviewImages);
	}

	public List<String> getReviewImages() {
		return reviewImages == null ? List.of() : List.copyOf(reviewImages);
	}
}
