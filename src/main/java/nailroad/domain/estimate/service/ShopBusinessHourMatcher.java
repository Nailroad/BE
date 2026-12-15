package nailroad.domain.estimate.service;

import java.time.DayOfWeek;
import java.time.LocalTime;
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
 * 고객에게 보이는 영업시간표와 같게, 그 날짜 요일의 영업시간만 본다. 영업시간 정보가 없는 요일은 휴무로 본다.
 * 자정을 넘기는 영업(예: 18:00~02:00)은 그날 18:00~자정까지만 영업시간으로 보고,
 * 다음 날 새벽(00:00~02:00)은 다음 날의 영업시간으로 치지 않는다.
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

	/** 시간 무관이면 그날 영업하는지, 시간 지정이면 그 시간이 그날 영업시간 안에 모두 들어가는지 본다. */
	public static boolean within(Map<DayOfWeek, DayHours> businessHours, PreferredSlot slot) {
		Interval open = openInterval(businessHours, slot.date().getDayOfWeek());
		if (open == null) {
			return false;
		}
		return slot.timeType() == SlotTimeType.ANY
			|| (!slot.startTime().isBefore(open.start()) && !slot.endTime().isAfter(open.end()));
	}

	/** 시간 무관이면 그날 영업하는지, 시간 지정이면 그 시간이 그날 영업시간과 조금이라도 겹치는지 본다. */
	public static boolean overlaps(Map<DayOfWeek, DayHours> businessHours, PreferredSlot slot) {
		Interval open = openInterval(businessHours, slot.date().getDayOfWeek());
		if (open == null) {
			return false;
		}
		return slot.timeType() == SlotTimeType.ANY
			|| (slot.startTime().isBefore(open.end()) && open.start().isBefore(slot.endTime()));
	}

	/** 그날의 영업 구간. 자정을 넘기면 자정까지로 자른다. 휴무면 null */
	private static Interval openInterval(Map<DayOfWeek, DayHours> businessHours, DayOfWeek day) {
		DayHours hours = businessHours.get(day);
		if (hours == null || Boolean.TRUE.equals(hours.closed())
				|| hours.opensAt() == null || hours.closesAt() == null) {
			return null;
		}
		LocalTime end = hours.closesAt().isAfter(hours.opensAt()) ? hours.closesAt() : LocalTime.MAX;
		return new Interval(hours.opensAt(), end);
	}

	private record Interval(LocalTime start, LocalTime end) {
	}
}
