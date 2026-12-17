package nailroad.domain.estimate.entity;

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
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.estimate.enums.SlotTimeType;
import nailroad.domain.shop.entity.Designer;

@Getter
@Entity
@Table(
	name = "estimate_schedule",
	uniqueConstraints = @UniqueConstraint(columnNames = {"estimate_response_id", "starts_at"})
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EstimateSchedule {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "estimate_schedule_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "estimate_response_id", nullable = false)
	private EstimateResponse estimateResponse;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "designer_id", nullable = false)
	private Designer designer;

	@Column(name = "starts_at", nullable = false)
	private LocalDateTime startsAt;

	@Column(name = "ends_at", nullable = false)
	private LocalDateTime endsAt;

	/**
	 * 사장님이 고른 시간 방식. 시간 무관(ANY)이면 그날 영업시간 전체를 starts_at~ends_at에 넣어,
	 * 고객은 그 안에서 예약 시간을 고른다. 컬럼이 생기기 전 일정은 비어 있으므로 시간 지정으로 본다.
	 */
	@Enumerated(EnumType.STRING)
	@Column(name = "time_type")
	private SlotTimeType timeType;

	@Builder
	public EstimateSchedule(
		EstimateResponse estimateResponse,
		Designer designer,
		LocalDateTime startsAt,
		LocalDateTime endsAt,
		SlotTimeType timeType
	) {
		this.estimateResponse = estimateResponse;
		this.designer = designer;
		this.startsAt = startsAt;
		this.endsAt = endsAt;
		this.timeType = timeType == null ? SlotTimeType.RANGE : timeType;
	}

	public SlotTimeType getTimeType() {
		return timeType == null ? SlotTimeType.RANGE : timeType;
	}
}
