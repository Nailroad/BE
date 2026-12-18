package nailroad.domain.estimate.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.enums.SlotTimeType;
import org.junit.jupiter.api.Test;

class EstimateScheduleTest {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 3);

	// 영업 10:10~11:20에 60분이면, 예약이 받아주는 첫 시작(10:30)이 11:30에 끝나 시작할 수 있는 시각이 없는지 확인합니다.
	@Test
	void hasNoStartTimeWhenTheFirstHalfHourStartRunsPastTheEnd() {
		assertEquals(List.of(), schedule(DAY.atTime(10, 10), DAY.atTime(11, 20)).startTimes(60));
	}

	// 시작이 30분 단위가 아니면 올림한 시각부터 시작하는지 확인합니다.
	@Test
	void roundsAnOffStepStartUpToTheNextHalfHour() {
		assertEquals(List.of(DAY.atTime(10, 30)), schedule(DAY.atTime(10, 10), DAY.atTime(11, 30)).startTimes(60));
	}

	// 30분 간격으로, 시작 + 소요 시간이 일정 종료를 넘지 않는 시각까지 모두 주는지 확인합니다.
	@Test
	void listsEveryHalfHourStartThatEndsInsideTheSchedule() {
		assertEquals(List.of(DAY.atTime(12, 0), DAY.atTime(12, 30), DAY.atTime(13, 0), DAY.atTime(13, 30)),
			schedule(DAY.atTime(12, 0), DAY.atTime(15, 0)).startTimes(90));
	}

	// 자정까지 영업(종료가 다음 날 00:00)이면 자정에 끝나는 시작까지 넣는지 확인합니다.
	@Test
	void allowsEndingExactlyAtMidnight() {
		List<LocalDateTime> starts = schedule(DAY.atTime(22, 0), DAY.plusDays(1).atStartOfDay()).startTimes(60);

		assertEquals(List.of(DAY.atTime(22, 0), DAY.atTime(22, 30), DAY.atTime(23, 0)), starts);
	}

	private static EstimateSchedule schedule(LocalDateTime startsAt, LocalDateTime endsAt) {
		return EstimateSchedule.builder().startsAt(startsAt).endsAt(endsAt).timeType(SlotTimeType.ANY).build();
	}
}
