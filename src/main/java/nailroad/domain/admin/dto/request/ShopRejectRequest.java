package nailroad.domain.admin.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

public record ShopRejectRequest(
	@Schema(description = "반려 사유 (선택, 최대 100자)", example = "사업자 정보를 확인할 수 없습니다.")
	@Size(max = 100)
	String reason
) {
}
