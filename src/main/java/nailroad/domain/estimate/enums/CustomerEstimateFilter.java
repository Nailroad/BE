package nailroad.domain.estimate.enums;

import java.util.EnumSet;
import java.util.Set;

/** 고객 견적 목록의 상태 탭. 견적 단위 상태(CustomerEstimateStatus)로 거른다. */
public enum CustomerEstimateFilter {
	/** 전체 */
	ALL(EnumSet.allOf(CustomerEstimateStatus.class)),
	/** 견적 요청 */
	REQUESTED(EnumSet.of(CustomerEstimateStatus.REQUESTED)),
	/** 견적 도착 */
	ARRIVED(EnumSet.of(CustomerEstimateStatus.ARRIVED)),
	/** 예약 완료 */
	RESERVED(EnumSet.of(CustomerEstimateStatus.RESERVED)),
	/** 만료/거절 */
	CLOSED(EnumSet.of(CustomerEstimateStatus.DECLINED, CustomerEstimateStatus.EXPIRED));

	private final Set<CustomerEstimateStatus> statuses;

	CustomerEstimateFilter(Set<CustomerEstimateStatus> statuses) {
		this.statuses = statuses;
	}

	public boolean includes(CustomerEstimateStatus status) {
		return statuses.contains(status);
	}
}
