package nailroad.domain.admin.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import nailroad.domain.image.enums.ImagePurpose;

public record EventCreateRequest(
	@Schema(description = "제목 (최대 100자)", example = "네일로드 오픈 이벤트")
	@NotBlank @Size(max = 100) String title,
	@Schema(description = "내용 (최대 2000자)", example = "첫 예약 고객에게 예약금을 돌려드려요.")
	@NotBlank @Size(max = 2000) String content,
	@Schema(description = "이미지 업로드 URL 발급(purpose=EVENT) 응답의 imageKey",
		example = "events/0b7a1f4e-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg")
	@NotNull @Pattern(regexp = IMAGE_KEY_PATTERN) String imageKey,
	@Schema(description = "노출 시작일. 이날부터 보여줍니다.", example = "2026-12-20")
	@NotNull LocalDate startDate,
	@Schema(description = "노출 종료일. 이날까지 보여줍니다.", example = "2026-12-31")
	@NotNull LocalDate endDate,
	@Schema(description = "노출 순서. 작은 값부터 보여주고, 같으면 최근에 등록한 배너가 먼저입니다.", example = "1")
	@NotNull @PositiveOrZero Integer displayOrder,
	@Schema(description = "공개 여부. false면 노출 기간이어도 숨깁니다.", example = "true")
	@NotNull Boolean visible,
	@Schema(description = "배너를 누르면 이동할 샵 ID. 고객에게 공개된 샵만 가능하고, 비우면 이벤트 상세를 보여줍니다.", example = "1")
	@Positive Long shopId
) {

	static final String IMAGE_KEY_PATTERN = "events/" + ImagePurpose.FILE_NAME_PATTERN;
}
