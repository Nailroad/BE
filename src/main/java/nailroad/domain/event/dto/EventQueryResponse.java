package nailroad.domain.event.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public final class EventQueryResponse {

	private EventQueryResponse() {
	}

	@Schema(name = "EventBanner")
	public record Banner(
		@Schema(description = "이벤트 ID. 배너를 누르면 이 ID로 이벤트 상세를 조회합니다.") Long eventId,
		@Schema(description = "배너 이미지 조회 URL") String imageUrl
	) {
	}
}
