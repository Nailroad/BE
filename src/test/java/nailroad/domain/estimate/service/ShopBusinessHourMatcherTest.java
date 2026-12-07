package nailroad.domain.estimate.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.shop.entity.Shop.DayHours;
import org.junit.jupiter.api.Test;

class ShopBusinessHourMatcherTest {

	// 2026-12-07은 월요일, 2026-12-08은 화요일이다.
	private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);
	private static final LocalDate TUESDAY = LocalDate.of(2026, 12, 8);

	/** 월요일 10~20시 영업, 화요일 휴무 */
	private static final Map<DayOfWeek, DayHours> HOURS = Map.of(
		DayOfWeek.MONDAY, open(10, 20),
		DayOfWeek.TUESDAY, new DayHours(true, null, null));

	/** 월요일 18시~다음 날 02시 영업, 화요일 휴무 */
	private static final Map<DayOfWeek, DayHours> OVERNIGHT = Map.of(
		DayOfWeek.MONDAY, open(18, 2),
		DayOfWeek.TUESDAY, new DayHours(true, null, null));

	// 시간 무관은 두 기준 모두 그날 영업하는지만 보는지 확인합니다.
	@Test
	void anyTimeDependsOnlyOnWhetherTheShopOpensThatDay() {
		assertTrue(ShopBusinessHourMatcher.within(HOURS, PreferredSlot.anyTime(MONDAY)));
		assertTrue(ShopBusinessHourMatcher.overlaps(HOURS, PreferredSlot.anyTime(MONDAY)));
		assertFalse(ShopBusinessHourMatcher.within(HOURS, PreferredSlot.anyTime(TUESDAY)));
		assertFalse(ShopBusinessHourMatcher.overlaps(HOURS, PreferredSlot.anyTime(TUESDAY)));
	}

	// 영업시간 정보가 없는 요일은 휴무로 보는지 확인합니다.
	@Test
	void missingDayIsTreatedAsClosed() {
		assertFalse(ShopBusinessHourMatcher.within(Map.of(), PreferredSlot.anyTime(MONDAY)));
		assertFalse(ShopBusinessHourMatcher.overlaps(Map.of(), PreferredSlot.anyTime(MONDAY)));
	}

	// 지정샵 기준: 시간 지정은 영업시간 안에 모두 들어가야 하는지 확인합니다.
	@Test
	void withinRequiresTheWholeRangeInsideOpeningHours() {
		assertTrue(ShopBusinessHourMatcher.within(HOURS, range(MONDAY, 10, 20)));
		assertTrue(ShopBusinessHourMatcher.within(HOURS, range(MONDAY, 13, 17)));
		assertFalse(ShopBusinessHourMatcher.within(HOURS, range(MONDAY, 9, 11)));
		assertFalse(ShopBusinessHourMatcher.within(HOURS, range(MONDAY, 19, 21)));
		assertFalse(ShopBusinessHourMatcher.within(HOURS, range(TUESDAY, 13, 17)));
	}

	// 여러 샵 기준: 시간 지정은 영업시간과 조금이라도 겹치면 되는지 확인합니다.
	@Test
	void overlapsAcceptsPartialOverlap() {
		assertTrue(ShopBusinessHourMatcher.overlaps(HOURS, range(MONDAY, 8, 11)));
		assertFalse(ShopBusinessHourMatcher.overlaps(HOURS, range(MONDAY, 8, 10)));
		assertFalse(ShopBusinessHourMatcher.overlaps(HOURS, range(MONDAY, 20, 22)));
	}

	// 자정을 넘겨 영업하는 샵은 그날 밤까지만 영업시간으로 보고,
	// 다음 날 새벽은 영업시간표대로 휴무로 보는지 확인합니다.
	@Test
	void overnightHoursCountOnlyForTheDayTheyStart() {
		assertTrue(ShopBusinessHourMatcher.within(OVERNIGHT, range(MONDAY, 22, 23)));
		assertTrue(ShopBusinessHourMatcher.overlaps(OVERNIGHT, range(MONDAY, 17, 19)));
		assertFalse(ShopBusinessHourMatcher.within(OVERNIGHT, range(TUESDAY, 0, 2)));
		assertFalse(ShopBusinessHourMatcher.overlaps(OVERNIGHT, range(TUESDAY, 0, 2)));
		assertFalse(ShopBusinessHourMatcher.within(OVERNIGHT, PreferredSlot.anyTime(TUESDAY)));
		assertFalse(ShopBusinessHourMatcher.overlaps(OVERNIGHT, PreferredSlot.anyTime(TUESDAY)));
	}

	// 다음 날이 영업일이어도 전날 새벽 영업을 이어 붙이지 않고, 그날 영업시간만 보는지 확인합니다.
	@Test
	void nextOpenDayUsesOnlyItsOwnHours() {
		Map<DayOfWeek, DayHours> hours = Map.of(DayOfWeek.MONDAY, open(18, 2), DayOfWeek.TUESDAY, open(10, 20));

		assertTrue(ShopBusinessHourMatcher.within(hours, range(TUESDAY, 10, 13)));
		assertFalse(ShopBusinessHourMatcher.within(hours, range(TUESDAY, 0, 2)));
	}

	// 지정샵은 일정이 모두 맞아야 하고, 여러 샵은 하나만 맞아도 되는지 확인합니다.
	@Test
	void withinAllNeedsEverySlotWhileOverlapsAnyNeedsOne() {
		List<PreferredSlot> mixed = List.of(range(MONDAY, 13, 15), PreferredSlot.anyTime(TUESDAY));

		assertFalse(ShopBusinessHourMatcher.withinAll(HOURS, mixed));
		assertTrue(ShopBusinessHourMatcher.overlapsAny(HOURS, mixed));
		assertTrue(ShopBusinessHourMatcher.withinAll(HOURS, List.of(range(MONDAY, 13, 15))));
	}

	private static DayHours open(int opens, int closes) {
		return new DayHours(false, LocalTime.of(opens, 0), LocalTime.of(closes, 0));
	}

	private static PreferredSlot range(LocalDate date, int start, int end) {
		return PreferredSlot.range(date, LocalTime.of(start, 0), LocalTime.of(end, 0));
	}
}
