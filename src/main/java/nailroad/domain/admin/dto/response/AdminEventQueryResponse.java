package nailroad.domain.admin.dto.response;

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
		@Schema(description = "홈 배너 이미지 조회 URL") String imageUrl,
		@Schema(description = "상세 이미지. 위에서 아래로 보여줄 순서입니다.") List<AdminImage> detailImages,
		@Schema(description = "노출 시작일") LocalDate startDate,
		@Schema(description = "노출 종료일") LocalDate endDate,
		@Schema(description = "노출 순서") int displayOrder,
		@Schema(description = "공개 여부") boolean visible,
		@Schema(description = "배너를 누르면 이동할 샵 ID. 없으면 이벤트 상세를 보여줍니다.") Long shopId
	) {
	}
}
