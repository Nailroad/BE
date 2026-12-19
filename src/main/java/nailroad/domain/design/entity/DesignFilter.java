package nailroad.domain.design.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.design.enums.FilterSource;
import nailroad.global.common.BaseCreatedEntity;

/** 디자인에 붙은 필터 항목. 누가 붙였는지 남겨, 관리자가 AI 검수에서 고친 결과를 AI 분류의 반례로 쓴다. */
@Getter
@Entity
@Table(
	name = "design_filter",
	uniqueConstraints = @UniqueConstraint(
		name = "uk_design_filter_design_option", columnNames = {"design_id", "filter_option_id"})
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DesignFilter extends BaseCreatedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "design_filter_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "design_id", nullable = false)
	private Design design;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "filter_option_id", nullable = false)
	private FilterOption filterOption;

	@Enumerated(EnumType.STRING)
	@Column(name = "source", nullable = false, length = 20)
	private FilterSource source;

	@Builder
	public DesignFilter(Design design, FilterOption filterOption, FilterSource source) {
		this.design = design;
		this.filterOption = filterOption;
		this.source = source;
	}
}
