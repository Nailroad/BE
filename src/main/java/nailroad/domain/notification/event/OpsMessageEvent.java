package nailroad.domain.notification.event;

import java.util.List;

/**
 * 운영팀이 처리할 일이 생겼음을 알리는 메시지. 고객 이름, 전화번호, 계좌 같은 개인정보는 담지 않는다.
 * 제목은 카드 밖에, 샵 이름과 안내 문구, 항목은 카드 안에 보여준다. 안내 문구는 없으면 null이다.
 */
public record OpsMessageEvent(String title, int color, String shopName, String description, List<Field> fields) {

	private static final int CORAL = 0xE54F5D;
	private static final int YELLOW = 0xF5B83D;

	/** 카드에 이름과 값으로 보여줄 항목. inline이면 옆 항목과 나란히 놓는다. */
	public record Field(String name, String value, boolean inline) {
	}

	public static OpsMessageEvent shopRegistered(String shopName) {
		return new OpsMessageEvent("새 입점 신청이 왔어요", CORAL, shopName,
			"신청 내용을 확인하고 승인 여부를 정해 주세요.", List.of());
	}

	public static OpsMessageEvent depositCheckRequired(Long reservationId, String shopName, String startsAt,
			String depositDueAt) {
		return new OpsMessageEvent("입금 확인이 필요해요", YELLOW, shopName, null, List.of(
			new Field("예약 번호", reservationId.toString(), true),
			new Field("시술", startsAt, true),
			new Field("입금 기한", depositDueAt, false)));
	}
}
