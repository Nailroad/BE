package nailroad.domain.design.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.design.enums.FilterType;
import nailroad.domain.design.enums.HashtagGroup;

/**
 * 디자인 분류 필터 항목(스타일·쉐입·컬러·해시태그). 항목 목록은 DB가 기준이며,
 * AI 분류는 노출 중인 항목 중에서만 고른다. 시즌이 지난 해시태그는 지우지 않고 노출만 끈다.
 */
@Getter
@Entity
@Table(
	name = "filter_option",
	uniqueConstraints = @UniqueConstraint(
		name = "uk_filter_option_type_code", columnNames = {"filter_type", "code"})
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FilterOption {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "filter_option_id")
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(name = "filter_type", nullable = false, length = 20)
	private FilterType filterType;

	/** 종류 안에서 고유한 코드. 기존 enum 이름(ONE_TONE, PINK, KNIT_NAIL 등)을 그대로 쓴다. */
	@Column(name = "code", nullable = false, length = 50)
	private String code;

	/** 화면에 보이는 이름(원톤, #니트네일 등) */
	@Column(name = "label", nullable = false, length = 50)
	private String label;

	@Enumerated(EnumType.STRING)
	@Column(name = "hashtag_group", length = 20)
	private HashtagGroup hashtagGroup;

	@Column(name = "is_exposed", nullable = false)
	private boolean exposed;

	@Column(name = "sort_order", nullable = false)
	private int sortOrder;

	@Builder
	public FilterOption(FilterType filterType, String code, String label, HashtagGroup hashtagGroup,
		boolean exposed, int sortOrder) {
		this.filterType = filterType;
		this.code = code;
		this.label = label;
		this.hashtagGroup = hashtagGroup;
		this.exposed = exposed;
		this.sortOrder = sortOrder;
	}
}
