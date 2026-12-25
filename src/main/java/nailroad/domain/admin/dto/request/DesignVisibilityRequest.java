package nailroad.domain.admin.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record DesignVisibilityRequest(
	@Schema(description = "공개 여부. false면 고객에게 보이지 않습니다.", example = "false")
	@NotNull Boolean visible
) {
}
