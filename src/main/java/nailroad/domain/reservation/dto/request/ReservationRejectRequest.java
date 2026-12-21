package nailroad.domain.reservation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

public record ReservationRejectRequest(
	@Schema(description = "거절 사유 (선택, 최대 255자)", example = "그날은 디자이너 휴무입니다.")
	@Size(max = 255)
	String reason
) {
}
