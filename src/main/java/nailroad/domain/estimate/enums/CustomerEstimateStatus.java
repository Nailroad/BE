package nailroad.domain.estimate.enums;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.reservation.enums.ReservationStatus;

/**
 * 고객 견적 목록·상세에 보여주는 견적 단위 상태. 견적 하나가 받은 샵 응답들을 보고 위에서부터 먼저 맞는 상태로 정한다.
 * 목록 쿼리(EstimateRepository.findCustomerPage)의 탭 조건과 같은 규칙이므로, 바꿀 때 함께 바꾼다.
 */
public enum CustomerEstimateStatus {
	/** 이 견적의 일정으로 잡은 예약이 진행 중이거나 시술이 끝났다. */
	RESERVED,
	/** 고객이 고를 수 있는(만료 전) 견적서가 하나 이상 있다. */
	ARRIVED,
	/** 도착한 견적서는 없고, 답변을 기다리는(만료 전) 샵이 남아 있다. */
	REQUESTED,
	/** 요청을 받은 모든 샵이 견적 요청이나 예약을 거절했다. */
	DECLINED,
	/** 그 밖의 경우: 아무도 답하지 않고 요청이 만료됐거나, 받은 견적서가 고르지 않은 채 만료됐다. */
	EXPIRED;

	/** 예약 완료로 보는 예약 상태. 거절·취소된 예약은 빠지므로, 남은 견적서가 유효하면 다시 견적 도착이 된다. */
	public static final Set<ReservationStatus> RESERVATION_STATUSES;

	static {
		Set<ReservationStatus> statuses = EnumSet.copyOf(ReservationStatus.ACTIVE_STATUSES);
		statuses.add(ReservationStatus.COMPLETED);
		RESERVATION_STATUSES = Set.copyOf(statuses);
	}

	public static CustomerEstimateStatus of(boolean reserved, Collection<EstimateResponse> responses,
			LocalDateTime now) {
		if (reserved) {
			return RESERVED;
		}
		if (responses.stream().anyMatch(response -> isOpen(response, EstimateResponseStatus.PROPOSED, now))) {
			return ARRIVED;
		}
		if (responses.stream().anyMatch(response -> isOpen(response, EstimateResponseStatus.PENDING, now))) {
			return REQUESTED;
		}
		if (!responses.isEmpty()
				&& responses.stream().allMatch(response -> response.getStatus() == EstimateResponseStatus.DECLINED)) {
			return DECLINED;
		}
		return EXPIRED;
	}

	/** 쿼리의 "status = ? and expiresAt > now"와 같다. 만료 시각이 비어 있으면 열려 있지 않은 것으로 본다. */
	private static boolean isOpen(EstimateResponse response, EstimateResponseStatus status, LocalDateTime now) {
		return response.getStatus() == status && response.getExpiresAt() != null && response.getExpiresAt().isAfter(now);
	}
}
