package nailroad.domain.estimate.entity;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.time.LocalDate;
import java.time.LocalTime;
import nailroad.domain.estimate.enums.SlotTimeType;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class PreferredSlotTest {

	private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
	private static final Validator VALIDATOR = FACTORY.getValidator();
	private static final LocalDate DATE = LocalDate.of(2026, 12, 3);

	@AfterAll
	static void close() {
		FACTORY.close();
	}

	// 시간 무관은 시간 없이, 시간 지정은 시작 < 종료일 때만 통과하는지 확인합니다.
	@Test
	void acceptsAnyTimeWithoutTimesAndRangeWithStartBeforeEnd() {
		assertTrue(VALIDATOR.validate(PreferredSlot.anyTime(DATE)).isEmpty());
		assertTrue(VALIDATOR.validate(PreferredSlot.range(DATE, LocalTime.of(13, 0), LocalTime.of(17, 0))).isEmpty());
	}

	// 시간 무관인데 시간을 보내거나, 시간 지정인데 시간이 없거나 거꾸로면 거절하는지 확인합니다.
	@Test
	void rejectsInconsistentTimes() {
		assertFalse(VALIDATOR.validate(
			new PreferredSlot(DATE, SlotTimeType.ANY, LocalTime.of(13, 0), null)).isEmpty());
		assertFalse(VALIDATOR.validate(new PreferredSlot(DATE, SlotTimeType.RANGE, null, null)).isEmpty());
		assertFalse(VALIDATOR.validate(
			PreferredSlot.range(DATE, LocalTime.of(17, 0), LocalTime.of(13, 0))).isEmpty());
		assertFalse(VALIDATOR.validate(
			PreferredSlot.range(DATE, LocalTime.of(13, 0), LocalTime.of(13, 0))).isEmpty());
	}

	// 날짜나 시간 선택 방식이 빠지면 거절하는지 확인합니다.
	@Test
	void requiresDateAndTimeType() {
		assertFalse(VALIDATOR.validate(new PreferredSlot(null, SlotTimeType.ANY, null, null)).isEmpty());
		assertFalse(VALIDATOR.validate(new PreferredSlot(DATE, null, null, null)).isEmpty());
	}
}
