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

/**
 * 필터 항목을 고르는 판정 기준. AI 분류 프롬프트가 이 기준을 그대로 읽어 쓴다.
 * filterType이 비어 있으면 여러 종류에 걸친 공통 기준이다.
 */
@Getter
@Entity
@Table(
	name = "filter_rule",
	uniqueConstraints = @UniqueConstraint(name = "uk_filter_rule_title", columnNames = "title")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FilterRule {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "filter_rule_id")
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(name = "filter_type", length = 20)
	private FilterType filterType;

	@Column(name = "title", nullable = false, length = 200)
	private String title;

	@Column(name = "criterion", nullable = false, columnDefinition = "TEXT")
	private String criterion;

	@Column(name = "example", columnDefinition = "TEXT")
	private String example;

	@Column(name = "sort_order", nullable = false)
	private int sortOrder;

	@Builder
	public FilterRule(FilterType filterType, String title, String criterion, String example, int sortOrder) {
		this.filterType = filterType;
		this.title = title;
		this.criterion = criterion;
		this.example = example;
		this.sortOrder = sortOrder;
	}
}
