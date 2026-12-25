package nailroad.domain.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record PreferredTagsRequest(
	@Schema(description = "고른 취향 사진들의 해시태그 code", example = "[\"KNIT_NAIL\", \"SOFT_NAIL\"]")
	@NotEmpty List<@NotBlank String> tagNames
) {
}
