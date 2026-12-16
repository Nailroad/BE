package nailroad.domain.estimate.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.RemovalType;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class EstimateCreateRequestTest {

	private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
	private static final Validator VALIDATOR = FACTORY.getValidator();
	private static final List<PreferredSlot> SLOTS = List.of(PreferredSlot.anyTime(LocalDate.of(2026, 12, 3)));
	private static final BigDecimal LAT = new BigDecimal("37.4979000");
	private static final BigDecimal LNG = new BigDecimal("127.0276000");
	private static final String UPLOADED_KEY = "estimates/7/123e4567-e89b-12d3-a456-426614174000.jpg";

	@AfterAll
	static void close() {
		FACTORY.close();
	}

	// 디자인 견적을 여러 샵(REGION)으로 보내면 요청 값 검증에서 거절하는지 확인합니다.
	@Test
	void rejectsDesignRequestToRegion() {
		Set<ConstraintViolation<EstimateCreateRequest>> violations = VALIDATOR.validate(
			region(12L, null));

		assertEquals(1, violations.size());
		assertEquals("designRequestSingle", violations.iterator().next().getPropertyPath().toString());
	}

	// 디자인 견적의 지정샵 요청과, 직접 업로드의 지정샵·여러 샵 요청은 통과하는지 확인합니다.
	@Test
	void acceptsDesignSingleAndUploadedSingleOrRegion() {
		assertTrue(VALIDATOR.validate(single(12L, null)).isEmpty());
		assertTrue(VALIDATOR.validate(single(null, UPLOADED_KEY)).isEmpty());
		assertTrue(VALIDATOR.validate(region(null, UPLOADED_KEY)).isEmpty());
	}

	private static EstimateCreateRequest single(Long designId, String imageKey) {
		return new EstimateCreateRequest(designId, imageKey, EstimateRequestType.SINGLE, 3L, null,
			null, null, null, null, SLOTS, false, RemovalType.NONE, null);
	}

	private static EstimateCreateRequest region(Long designId, String imageKey) {
		return new EstimateCreateRequest(designId, imageKey, EstimateRequestType.REGION, null,
			List.of(21L), LAT, LNG, "강남역", 3, SLOTS, false, RemovalType.NONE, null);
	}
}
