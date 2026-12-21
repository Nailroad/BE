package nailroad.domain.estimate.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalType;
import org.junit.jupiter.api.Test;

class EstimateResponseTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 0);
	private static final LocalDate TOMORROW = NOW.toLocalDate().plusDays(1);

	// 견적서를 보내면 답변 내용과 시각을 저장하고, 마지막 희망 날짜가 멀면 답변 후 24시간에 만료되는지 확인합니다.
	@Test
	void proposalExpiresTwentyFourHoursAfterTheAnswer() {
		EstimateResponse response = pending(List.of(PreferredSlot.anyTime(TOMORROW),
			PreferredSlot.anyTime(TOMORROW.plusDays(5))));

		response.propose(55000, 120, "젤 제거 포함", NOW);

		assertEquals(EstimateResponseStatus.PROPOSED, response.getStatus());
		assertEquals(55000, response.getPrice());
		assertEquals(120, response.getDurationTimes());
		assertEquals("젤 제거 포함", response.getShopNote());
		assertEquals(NOW, response.getRespondedAt());
		assertEquals(NOW.plusHours(24), response.getExpiresAt());
	}

	// 마지막 희망 날짜 00:00이 답변 후 24시간보다 빠르면 그 시각에 만료되는지 확인합니다.
	@Test
	void proposalExpiresWhenTheLastPreferredDateStarts() {
		EstimateResponse response = pending(List.of(PreferredSlot.anyTime(TOMORROW)));

		response.propose(55000, null, null, NOW);

		assertEquals(TOMORROW.atStartOfDay(), response.getExpiresAt());
	}

	// 대기 중이 아닌 응답에는 견적서를 보낼 수 없는지 확인합니다.
	@Test
	void onlyPendingResponsesCanBeProposed() {
		EstimateResponse response = pending(List.of(PreferredSlot.anyTime(TOMORROW)));
		response.propose(55000, null, null, NOW);

		assertThrows(IllegalStateException.class, () -> response.propose(60000, null, null, NOW));
	}

	// 시술 불가로 거절하면 사유와 답변 시각을 저장하고, 다시 답할 수 없는지 확인합니다.
	@Test
	void declineStoresReasonAndClosesTheRequest() {
		EstimateResponse response = pending(List.of(PreferredSlot.anyTime(TOMORROW)));

		response.decline("디자인 시술이 어려워요", NOW);

		assertEquals(EstimateResponseStatus.DECLINED, response.getStatus());
		assertEquals("디자인 시술이 어려워요", response.getDeclineReason());
		assertEquals(NOW, response.getRespondedAt());
		assertFalse(response.isAnswerable(NOW));
		assertThrows(IllegalStateException.class, () -> response.decline("다시", NOW));
		assertThrows(IllegalStateException.class, () -> response.propose(60000, null, null, NOW));
	}

	// 대기 중이어도 만료 시각이 지나면 답할 수 없는지 확인합니다.
	@Test
	void pendingResponseIsAnswerableOnlyBeforeItExpires() {
		EstimateResponse response = pending(List.of(PreferredSlot.anyTime(TOMORROW)));

		assertTrue(response.isAnswerable(NOW.plusHours(24).minusSeconds(1)));
		assertFalse(response.isAnswerable(NOW.plusHours(24)));
	}

	private static EstimateResponse pending(List<PreferredSlot> slots) {
		Estimate estimate = Estimate.builder().estimateImageUrl("estimates/x.jpg")
			.requestType(EstimateRequestType.SINGLE).preferredSlots(slots)
			.expiresAt(NOW.plusHours(24)).removalType(RemovalType.NONE).build();
		return EstimateResponse.builder().estimate(estimate).status(EstimateResponseStatus.PENDING)
			.expiresAt(estimate.getExpiresAt()).build();
	}
}
