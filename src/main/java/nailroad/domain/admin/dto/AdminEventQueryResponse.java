package nailroad.domain.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

public final class AdminEventQueryResponse {

	private AdminEventQueryResponse() {
	}

	@Schema(name = "AdminEventList")
	public record ListResponse(
		@Schema(description = "조회한 배너 수") int totalCount,
		@Schema(description = "노출 순서") List<Item> events
	) {
	}

	@Schema(name = "AdminEventItem")
	public record Item(
		Long eventId,
		String title,
		String content,
		@Schema(description = "이미지 키. 이미지를 바꾸지 않고 수정할 때 그대로 보냅니다.") String imageKey,
		@Schema(description = "이미지 조회 URL") String imageUrl,
		@Schema(description = "노출 시작일") LocalDate startDate,
		@Schema(description = "노출 종료일") LocalDate endDate,
		@Schema(description = "노출 순서") int displayOrder,
		@Schema(description = "공개 여부") boolean visible
	) {
	}
}
