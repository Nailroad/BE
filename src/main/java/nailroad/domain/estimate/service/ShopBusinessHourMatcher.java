package nailroad.domain.estimate.service;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.SlotTimeType;
import nailroad.domain.shop.entity.Shop.DayHours;

/**
 * 고객이 고른 희망 일정과 샵 영업시간을 비교한다.
 * <ul>
 *   <li>지정샵 요청: 고객이 샵 영업시간을 보고 고르므로, 모든 일정이 영업시간 안에 있어야 한다({@link #withinAll}).</li>
 *   <li>여러 샵 요청: 영업시간과 무관하게 고르므로, 일정 하나라도 영업시간과 겹치는 샵에만 보낸다({@link #overlapsAny}).</li>
 * </ul>
 * 영업시간 정보가 없는 요일은 휴무로 본다. 자정을 넘기는 영업(예: 18:00~02:00)은
 * 그날 18:00~자정과 다음 날 자정~02:00을 영업시간으로 본다.
 */
public final class ShopBusinessHourMatcher {

	private ShopBusinessHourMatcher() {
	}

	/** 모든 일정이 영업시간 안에 있으면 true (지정샵 요청) */
	public static boolean withinAll(Map<DayOfWeek, DayHours> businessHours, List<PreferredSlot> slots) {
		return slots.stream().allMatch(slot -> within(businessHours, slot));
	}

	/** 일정 하나라도 영업시간과 겹치면 true (여러 샵 요청) */
	public static boolean overlapsAny(Map<DayOfWeek, DayHours> businessHours, List<PreferredSlot> slots) {
		return slots.stream().anyMatch(slot -> overlaps(businessHours, slot));
	}

	/** 시간 무관이면 그날 영업하는지, 시간 지정이면 그 시간이 영업시간 한 구간 안에 모두 들어가는지 본다. */
	public static boolean within(Map<DayOfWeek, DayHours> businessHours, PreferredSlot slot) {
		if (slot.timeType() == SlotTimeType.ANY) {
			return opensOn(businessHours, slot.date().getDayOfWeek());
		}
		return openIntervals(businessHours, slot.date().getDayOfWeek()).stream()
			.anyMatch(open -> !slot.startTime().isBefore(open.start()) && !slot.endTime().isAfter(open.end()));
	}

	/** 시간 무관이면 그날 영업하는지, 시간 지정이면 그 시간이 영업시간과 조금이라도 겹치는지 본다. */
	public static boolean overlaps(Map<DayOfWeek, DayHours> businessHours, PreferredSlot slot) {
		if (slot.timeType() == SlotTimeType.ANY) {
			return opensOn(businessHours, slot.date().getDayOfWeek());
		}
		return openIntervals(businessHours, slot.date().getDayOfWeek()).stream()
			.anyMatch(open -> slot.startTime().isBefore(open.end()) && open.start().isBefore(slot.endTime()));
	}

	private static boolean opensOn(Map<DayOfWeek, DayHours> businessHours, DayOfWeek day) {
		return open(businessHours.get(day)) != null;
	}

	/** 그날 영업 구간과, 전날 자정을 넘겨 이어지는 영업 구간 */
	private static List<Interval> openIntervals(Map<DayOfWeek, DayHours> businessHours, DayOfWeek day) {
		List<Interval> intervals = new ArrayList<>(2);
		DayHours today = open(businessHours.get(day));
		if (today != null) {
			LocalTime end = today.closesAt().isAfter(today.opensAt()) ? today.closesAt() : LocalTime.MAX;
			intervals.add(new Interval(today.opensAt(), end));
		}
		DayHours yesterday = open(businessHours.get(day.minus(1)));
		if (yesterday != null && !yesterday.closesAt().isAfter(yesterday.opensAt())) {
			intervals.add(new Interval(LocalTime.MIDNIGHT, yesterday.closesAt()));
		}
		return intervals;
	}

	private static DayHours open(DayHours hours) {
		if (hours == null || Boolean.TRUE.equals(hours.closed())
				|| hours.opensAt() == null || hours.closesAt() == null) {
			return null;
		}
		return hours;
	}

	private record Interval(LocalTime start, LocalTime end) {
	}
}
