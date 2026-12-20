package nailroad.domain.admin.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** 바꿀 항목만 보낸다. 보내지 않은 항목은 기존 값을 유지한다. */
public record EventUpdateRequest(
	@Schema(description = "제목 (최대 100자)", example = "네일로드 오픈 이벤트")
	@Size(max = 100) @Pattern(regexp = NOT_BLANK_PATTERN, message = "제목을 입력해 주세요.") String title,
	@Schema(description = "내용 (최대 2000자)", example = "첫 예약 고객에게 예약금을 돌려드려요.")
	@Size(max = 2000) @Pattern(regexp = NOT_BLANK_PATTERN, message = "내용을 입력해 주세요.") String content,
	@Schema(description = "이미지를 바꿀 때 보내는 새 이미지 업로드 URL 발급(purpose=EVENT) 응답의 imageKey",
		example = "events/0b7a1f4e-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg")
	@Pattern(regexp = EventCreateRequest.IMAGE_KEY_PATTERN) String imageKey,
	@Schema(description = "노출 시작일. 이날부터 보여줍니다.", example = "2026-12-20") LocalDate startDate,
	@Schema(description = "노출 종료일. 이날까지 보여줍니다.", example = "2026-12-31") LocalDate endDate,
	@Schema(description = "노출 순서. 작은 값부터 보여주고, 같으면 최근에 등록한 배너가 먼저입니다.", example = "1")
	@PositiveOrZero Integer displayOrder,
	@Schema(description = "공개 여부. false면 노출 기간이어도 숨깁니다.", example = "true") Boolean visible,
	@Schema(description = "배너를 누르면 이동할 샵 ID. 0을 보내면 샵 연결을 끊고 이벤트 상세를 보여줍니다.", example = "1")
	@PositiveOrZero Long shopId
) {

	private static final String NOT_BLANK_PATTERN = "(?s).*\\P{javaWhitespace}.*";

	@JsonIgnore
	@AssertTrue(message = "수정할 배너 정보를 한 항목 이상 입력해 주세요.")
	public boolean isUpdateRequested() {
		return title != null || content != null || imageKey != null || startDate != null || endDate != null
			|| displayOrder != null || visible != null || shopId != null;
	}
}
