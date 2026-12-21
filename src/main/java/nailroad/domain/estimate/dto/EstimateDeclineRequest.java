package nailroad.domain.estimate.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import nailroad.domain.estimate.entity.EstimateResponse;

@Schema(name = "EstimateDeclineRequest")
public record EstimateDeclineRequest(
	@Schema(description = "시술 불가 사유 (최대 20자)", example = "해당 디자인은 시술이 어려워요")
	@NotBlank @Size(max = EstimateResponse.DECLINE_REASON_MAX_LENGTH) String reason
) {
}
