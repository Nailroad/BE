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
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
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

	/** 고객이 고를 수 있는 예약 시작 시각의 간격(분). 정시와 30분에만 시작할 수 있다. 예약 신청도 같은 값으로 검사한다. */
	public static final int START_TIME_STEP_MINUTES = 30;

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

	/** 시간이 겹치면 true. 맞닿은 일정(10~12시와 12~14시)은 겹치지 않는다. */
	public boolean overlaps(EstimateSchedule other) {
		return startsAt.isBefore(other.endsAt) && other.startsAt.isBefore(endsAt);
	}

	/**
	 * 이 일정 안에서 고객이 예약을 시작할 수 있는 시각(30분 단위, 시작 + 소요 시간이 일정 안에 끝나는 시각).
	 * 다른 예약과 겹치는지는 보지 않는다. 겹침은 예약 신청 때 디자이너를 잠그고 확인한다.
	 */
	public List<LocalDateTime> startTimes(int durationMinutes) {
		List<LocalDateTime> times = new ArrayList<>();
		for (LocalDateTime start = firstStepAtOrAfter(startsAt);
				!start.plusMinutes(durationMinutes).isAfter(endsAt);
				start = start.plusMinutes(START_TIME_STEP_MINUTES)) {
			times.add(start);
		}
		return times;
	}

	/** 30분 단위로 올림한 시각. 10:10 → 10:30, 10:30 → 10:30 */
	private static LocalDateTime firstStepAtOrAfter(LocalDateTime time) {
		LocalDateTime floored = time.truncatedTo(ChronoUnit.HOURS)
			.plusMinutes(time.getMinute() / START_TIME_STEP_MINUTES * START_TIME_STEP_MINUTES);
		return floored.equals(time) ? floored : floored.plusMinutes(START_TIME_STEP_MINUTES);
	}
}
