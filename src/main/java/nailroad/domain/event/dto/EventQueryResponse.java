package nailroad.domain.event.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

public final class EventQueryResponse {

	private EventQueryResponse() {
	}

	@Schema(name = "EventBanner")
	public record Banner(
		@Schema(description = "이벤트 ID. shopId가 없으면 이 ID로 이벤트 상세를 조회합니다.") Long eventId,
		@Schema(description = "배너 이미지 조회 URL") String imageUrl,
		@Schema(description = "배너를 누르면 이동할 샵 ID. 없으면 이벤트 상세를 보여줍니다.") Long shopId
	) {
	}

	@Schema(name = "EventDetail")
	public record Detail(
		Long eventId,
		String title,
		@Schema(description = "홈 배너 이미지 조회 URL") String imageUrl,
		@Schema(description = "상세 이미지 조회 URL. 위에서 아래로 보여줄 순서입니다.") List<String> detailImageUrls,
		@Schema(description = "이벤트 시작일") LocalDate startDate,
		@Schema(description = "이벤트 종료일. 이날까지 진행합니다.") LocalDate endDate
	) {
	}
}
