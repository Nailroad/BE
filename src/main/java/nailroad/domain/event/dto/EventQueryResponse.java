package nailroad.domain.event.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

public final class EventQueryResponse {

	private EventQueryResponse() {
	}

	@Schema(name = "EventBanner")
	public record Banner(
		@Schema(description = "이벤트 ID. 배너를 누르면 이 ID로 이벤트 상세를 조회합니다.") Long eventId,
		@Schema(description = "배너 이미지 조회 URL") String imageUrl
	) {
	}

	@Schema(name = "EventDetail")
	public record Detail(
		Long eventId,
		String title,
		String content,
		@Schema(description = "이미지 조회 URL") String imageUrl,
		@Schema(description = "이벤트 시작일") LocalDate startDate,
		@Schema(description = "이벤트 종료일. 이날까지 진행합니다.") LocalDate endDate
	) {
	}
}
