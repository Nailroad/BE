package nailroad.domain.admin.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

public record ReservationCancelRequest(
	@Schema(description = "취소 사유 (선택, 최대 100자). 고객과 사장님의 예약 상세에 표시됩니다.", example = "샵 사정으로 시술이 어렵습니다.")
	@Size(max = 100)
	String reason
) {
}
