package nailroad.domain.design.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record DesignOrderRequest(
	@Schema(description = "샵의 모든 디자인 ID를 노출할 순서대로 보냅니다.", example = "[3, 1, 2]")
	@NotEmpty List<@NotNull Long> designIds
) {
}
