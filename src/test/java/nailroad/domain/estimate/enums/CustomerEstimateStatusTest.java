package nailroad.domain.estimate.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.reservation.enums.ReservationStatus;
import org.junit.jupiter.api.Test;

class CustomerEstimateStatusTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 0);

	// 예약이 있으면 남은 응답이 만료됐어도 예약 완료로 보는지 확인합니다.
	@Test
	void reservedWinsOverEverything() {
		assertEquals(CustomerEstimateStatus.RESERVED, CustomerEstimateStatus.of(true,
			List.of(response(EstimateResponseStatus.PROPOSED, NOW.minusHours(1))), NOW));
	}

	// 유효한 견적서가 하나라도 있으면, 대기 중인 샵이 있어도 견적 도착으로 보는지 확인합니다.
	@Test
	void arrivedWhenAnyProposalIsStillOpen() {
		assertEquals(CustomerEstimateStatus.ARRIVED, CustomerEstimateStatus.of(false, List.of(
			response(EstimateResponseStatus.PENDING, NOW.plusHours(1)),
			response(EstimateResponseStatus.PROPOSED, NOW.plusHours(1))), NOW));
	}

	// 견적서가 없고 대기 중인 샵이 남아 있으면 견적 요청으로 보는지 확인합니다.
	@Test
	void requestedWhileAShopIsStillAnswering() {
		assertEquals(CustomerEstimateStatus.REQUESTED, CustomerEstimateStatus.of(false, List.of(
			response(EstimateResponseStatus.DECLINED, NOW.plusHours(1)),
			response(EstimateResponseStatus.PENDING, NOW.plusHours(1))), NOW));
	}

	// 모든 샵이 거절했으면 견적 거절로 보는지 확인합니다.
	@Test
	void declinedWhenEveryShopDeclined() {
		assertEquals(CustomerEstimateStatus.DECLINED, CustomerEstimateStatus.of(false, List.of(
			response(EstimateResponseStatus.DECLINED, NOW.plusHours(1)),
			response(EstimateResponseStatus.DECLINED, NOW.plusHours(1))), NOW));
	}

	// 만료 시각이 지난(경계 포함) 대기·견적서만 남았거나 거절과 섞여 있으면 견적 만료로 보는지 확인합니다.
	@Test
	void expiredOtherwise() {
		assertEquals(CustomerEstimateStatus.EXPIRED, CustomerEstimateStatus.of(false, List.of(
			response(EstimateResponseStatus.PENDING, NOW)), NOW));
		assertEquals(CustomerEstimateStatus.EXPIRED, CustomerEstimateStatus.of(false, List.of(
			response(EstimateResponseStatus.PROPOSED, NOW.minusMinutes(1)),
			response(EstimateResponseStatus.DECLINED, NOW.plusHours(1))), NOW));
		assertEquals(CustomerEstimateStatus.EXPIRED, CustomerEstimateStatus.of(false, List.of(), NOW));
	}

	// 진행 중이거나 시술이 끝난 예약만 예약 완료로 세고, 거절·취소된 예약은 빼는지 확인합니다.
	@Test
	void countsActiveAndCompletedReservationsOnly() {
		assertTrue(CustomerEstimateStatus.RESERVATION_STATUSES.containsAll(ReservationStatus.ACTIVE_STATUSES));
		assertTrue(CustomerEstimateStatus.RESERVATION_STATUSES.contains(ReservationStatus.COMPLETED));
		assertFalse(CustomerEstimateStatus.RESERVATION_STATUSES.contains(ReservationStatus.CANCELLED));
		assertFalse(CustomerEstimateStatus.RESERVATION_STATUSES.contains(ReservationStatus.REJECTED));
		assertFalse(CustomerEstimateStatus.RESERVATION_STATUSES.contains(ReservationStatus.CANCELLED_UNPAID));
	}

	private static EstimateResponse response(EstimateResponseStatus status, LocalDateTime expiresAt) {
		return EstimateResponse.builder().status(status).expiresAt(expiresAt).build();
	}
}
