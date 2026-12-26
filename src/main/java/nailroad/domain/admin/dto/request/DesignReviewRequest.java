package nailroad.domain.admin.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 디자인에 남길 태그 전체. 디자인 필터 목록 조회의 code를 보낸다. */
public record DesignReviewRequest(
	@Schema(description = "스타일 코드 (1개 이상)", example = "[\"SYRUP\"]") @NotEmpty List<@NotNull String> styles,
	@Schema(description = "쉐입 코드 (1개 이상)", example = "[\"OVAL\"]") @NotEmpty List<@NotNull String> shapes,
	@Schema(description = "메인 컬러 코드 (1개)", example = "[\"PINK\"]")
	@NotNull @Size(min = 1, max = 1) List<@NotNull String> colors,
	@Schema(description = "해시태그 코드 (1개 이상)", example = "[\"KNIT_NAIL\"]") @NotEmpty List<@NotNull String> hashtags
) {
}
