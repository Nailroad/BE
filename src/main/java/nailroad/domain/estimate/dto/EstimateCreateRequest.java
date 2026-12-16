package nailroad.domain.estimate.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.RemovalType;

public record EstimateCreateRequest(
	@Schema(description = "디자인 상세에서 요청할 때의 디자인 ID. imageKey와 둘 중 하나만 보낸다. 디자인 요청은 SINGLE이고 shopId가 디자인의 샵이어야 한다.", example = "12")
	@Positive Long designId,

	@Schema(description = "매칭(직접 업로드)으로 요청할 때 ESTIMATE 용도로 발급받은 이미지 키. designId와 둘 중 하나만 보낸다.")
	String imageKey,

	@Schema(description = "SINGLE(지정샵) 또는 REGION(여러 샵)", example = "SINGLE")
	@NotNull EstimateRequestType requestType,

	@Schema(description = "SINGLE일 때 견적을 요청할 샵 ID", example = "3")
	@Positive Long shopId,

	@Schema(description = "REGION일 때 후보 샵 목록(GET /api/v1/estimates/candidate-shops)에서 고객이 고른 샵 ID. 최대 30개",
		example = "[21, 22]")
	@Size(max = 30) List<@NotNull @Positive Long> shopIds,

	@Schema(description = "REGION일 때 선택 위치의 위도")
	@DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,

	@Schema(description = "REGION일 때 선택 위치의 경도")
	@DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,

	@Schema(description = "REGION일 때 선택 위치 이름")
	@Size(max = 255) String selectedLocation,

	@Schema(description = "REGION일 때 검색 반경(km). 1, 3, 5 중 하나")
	Integer radiusKm,

	@Schema(description = "희망 일정. 내일부터 14일 후까지 여러 날짜를 고를 수 있고, 날짜마다 시간 무관(ANY) 또는 시간 지정(RANGE, 1시간 단위)")
	@NotEmpty @Size(max = 14) List<@NotNull @Valid PreferredSlot> preferredSlots,

	@Schema(description = "연장 필요 여부", example = "false")
	@NotNull Boolean extensionRequired,

	@Schema(description = "제거 필요 여부. NONE(아니요), SAME_SALON(자샵 제거), DIFFERENT_SALON(타샵 제거)", example = "NONE")
	@NotNull RemovalType removalType,

	@Schema(description = "시술 참고사항 (최대 30자)", example = "손톱이 짧아요")
	@Size(max = 30) String customerRequest
) {
	/** 디자인은 샵에 속하므로, 디자인 상세에서는 그 샵에만(지정샵) 요청할 수 있다. */
	@JsonIgnore
	@AssertTrue(message = "디자인 견적은 디자인을 올린 샵에만 요청할 수 있습니다.")
	public boolean isDesignRequestSingle() {
		return designId == null || requestType != EstimateRequestType.REGION;
	}
}
