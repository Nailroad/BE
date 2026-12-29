package nailroad.domain.estimate.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import nailroad.domain.estimate.dto.EstimateProposalRequest.Schedule;
import nailroad.domain.estimate.enums.SlotTimeType;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class EstimateProposalRequestTest {

	private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
	private static final Validator VALIDATOR = FACTORY.getValidator();
	private static final LocalDate DATE = LocalDate.of(2026, 12, 3);
	private static final Schedule ANY = new Schedule(DATE, SlotTimeType.ANY, null, null, 5L);

	@AfterAll
	static void close() {
		FACTORY.close();
	}

	// 가격, 10분 단위 소요 시간, 일정이 있으면 통과하는지 확인합니다.
	@Test
	void acceptsValidProposal() {
		assertTrue(VALIDATOR.validate(new EstimateProposalRequest(68000, 90, List.of(ANY))).isEmpty());
	}

	// 소요 시간이 10분 단위가 아니면 거절하는지 확인합니다.
	@Test
	void rejectsDurationOffTenMinuteStep() {
		assertEquals(1, VALIDATOR.validate(new EstimateProposalRequest(68000, 95, List.of(ANY))).size());
	}

	// 일정이 없으면 거절하는지 확인합니다.
	@Test
	void rejectsEmptySchedules() {
		assertEquals(1, VALIDATOR.validate(new EstimateProposalRequest(68000, 90, List.of())).size());
	}

	// 14일 동안 날짜마다 떨어진 시간대를 여러 개 담은 일정은 통과하고, 최대 개수를 넘으면 거절하는지 확인합니다.
	@Test
	void limitsScheduleCount() {
		assertTrue(VALIDATOR.validate(
			new EstimateProposalRequest(68000, 90, Collections.nCopies(14 * 12, ANY))).isEmpty());
		assertEquals(1, VALIDATOR.validate(
			new EstimateProposalRequest(68000, 90, Collections.nCopies(14 * 12 + 1, ANY))).size());
	}

	// 시간 무관인데 시간이 있거나, 시간 지정인데 시작이 종료보다 늦으면 거절하는지 확인합니다.
	@Test
	void rejectsInconsistentTimeRange() {
		Schedule anyWithTime = new Schedule(DATE, SlotTimeType.ANY, LocalTime.of(10, 0), LocalTime.of(12, 0), 5L);
		Schedule reversed = new Schedule(DATE, SlotTimeType.RANGE, LocalTime.of(15, 0), LocalTime.of(13, 0), 5L);
		Schedule missing = new Schedule(DATE, SlotTimeType.RANGE, LocalTime.of(13, 0), null, 5L);

		for (Schedule schedule : List.of(anyWithTime, reversed, missing)) {
			assertEquals(1, VALIDATOR.validate(new EstimateProposalRequest(68000, 90, List.of(schedule))).size());
		}
	}

	// 시술 불가 사유는 비어 있거나 20자를 넘으면 거절하는지 확인합니다.
	@Test
	void validatesDeclineReason() {
		assertTrue(VALIDATOR.validate(new EstimateDeclineRequest("디자인 시술이 어려워요")).isEmpty());
		assertEquals(1, VALIDATOR.validate(new EstimateDeclineRequest(" ")).size());
		assertEquals(1, VALIDATOR.validate(new EstimateDeclineRequest("가".repeat(21))).size());
	}
}
