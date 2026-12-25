package nailroad.domain.estimate.service;

import java.math.BigDecimal;
import java.util.Set;
import nailroad.domain.estimate.code.EstimateErrorCode;
import nailroad.global.exception.CustomException;

/** 여러 샵 견적의 검색 범위(선택 위치 + 반경). 후보 샵 조회와 여러 샵 요청 등록이 같은 규칙으로 검증한다. */
final class EstimateSearchArea {

	static final Set<Double> ALLOWED_RADIUS_KM = Set.of(0.5, 1.0, 1.5);

	private EstimateSearchArea() {
	}

	/** 위치가 없으면 TARGET_REQUIRED, 반경이 없거나 0.5/1/1.5가 아니면 INVALID_RADIUS. */
	static void validate(BigDecimal latitude, BigDecimal longitude, Double radiusKm) {
		if (latitude == null || longitude == null) {
			throw new CustomException(EstimateErrorCode.TARGET_REQUIRED);
		}
		if (radiusKm == null || !ALLOWED_RADIUS_KM.contains(radiusKm)) {
			throw new CustomException(EstimateErrorCode.INVALID_RADIUS);
		}
	}
}
