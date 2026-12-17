package nailroad.domain.estimate.enums;

import java.util.EnumSet;
import java.util.Set;

/**
 * 사장님 견적 목록의 상태 탭.
 * 상태는 화면에 보이는 상태로 거른다. 응답 만료 시각이 지난 PENDING / PROPOSED는 EXPIRED로 본다.
 */
public enum EstimateListFilter {
	/** 전체 */
	ALL(EnumSet.allOf(EstimateResponseStatus.class)),
	/** 응답 대기 */
	PENDING(EnumSet.of(EstimateResponseStatus.PENDING)),
	/** 응답 완료 */
	PROPOSED(EnumSet.of(EstimateResponseStatus.PROPOSED)),
	/** 만료/거절 */
	CLOSED(EnumSet.of(EstimateResponseStatus.DECLINED, EstimateResponseStatus.EXPIRED,
		EstimateResponseStatus.AUTO_CLOSED));

	private final Set<EstimateResponseStatus> statuses;

	EstimateListFilter(Set<EstimateResponseStatus> statuses) {
		this.statuses = statuses;
	}

	public Set<EstimateResponseStatus> getStatuses() {
		return Set.copyOf(statuses);
	}
}
