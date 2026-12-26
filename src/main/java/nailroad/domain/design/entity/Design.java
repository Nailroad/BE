package nailroad.domain.design.entity;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.shop.entity.Shop;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Entity
@Table(name = "design")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Design {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "design_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "shop_id", nullable = false)
	private Shop shop;

	@Column(name = "name")
	private String name;

	@Column(name = "design_image_url")
	private String designImageUrl;

	@Column(name = "image_width")
	private Integer imageWidth;

	@Column(name = "image_height")
	private Integer imageHeight;

	/** 샵 안에서의 노출 순서. 작을수록 앞이고, 값이 같으면 먼저 등록한 디자인이 앞이다. */
	@Column(name = "sort_order", nullable = false)
	@ColumnDefault("0")
	private int sortOrder;

	/** 고객에게 공개하는지 여부. 숨겨도 기존 견적에는 계속 보여준다. */
	@Column(name = "visible", nullable = false)
	@ColumnDefault("true")
	private boolean visible = true;

	/** 관리자가 AI 분류를 마지막으로 검수한 시각. null이면 검수 대기다. */
	@Column(name = "reviewed_at")
	private LocalDateTime reviewedAt;

	/** 첫 검수 직전에 AI가 붙여 둔 태그("STYLE:SYRUP" 형식). 관리자가 고친 결과와 비교해 AI 분류의 반례로 쓴다. */
	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "ai_filters")
	private List<String> aiFilters;

	/** 사장님이나 관리자가 삭제한 시각. 기존 견적이 디자인 정보를 계속 보여줄 수 있게 행은 남긴다. */
	@Column(name = "deleted_at")
	private LocalDateTime deletedAt;

	@Builder
	public Design(
		Shop shop,
		String name,
		String designImageUrl,
		Integer imageWidth,
		Integer imageHeight,
		int sortOrder
	) {
		this.shop = shop;
		this.name = name;
		this.designImageUrl = designImageUrl;
		this.imageWidth = imageWidth;
		this.imageHeight = imageHeight;
		this.sortOrder = sortOrder;
	}

	public void changeSortOrder(int sortOrder) {
		this.sortOrder = sortOrder;
	}

	public void changeVisibility(boolean visible) {
		this.visible = visible;
	}

	/** 검수 완료로 처리한다. AI 원래 결과는 첫 검수 때만 저장하고 다시 고칠 때는 바꾸지 않는다. */
	public void completeReview(LocalDateTime reviewedAt, List<String> aiFilters) {
		if (this.reviewedAt == null) {
			this.aiFilters = aiFilters;
		}
		this.reviewedAt = reviewedAt;
	}

	public void delete(LocalDateTime deletedAt) {
		this.deletedAt = deletedAt;
	}
}
