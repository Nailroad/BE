package nailroad.domain.estimate.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.RemovalItem;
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

	// 연장이 필요한데 연장 개수가 없으면 거절하는지 확인합니다.
	@Test
	void rejectsExtensionWithoutCount() {
		Set<ConstraintViolation<EstimateCreateRequest>> violations = VALIDATOR.validate(
			treatment(true, null, RemovalType.NONE, null));

		assertEquals(1, violations.size());
		assertEquals("extensionCountPresent", violations.iterator().next().getPropertyPath().toString());
	}

	// 자샵·타샵 제거인데 제거 항목을 고르지 않으면 거절하는지 확인합니다.
	@Test
	void rejectsRemovalWithoutItems() {
		Set<ConstraintViolation<EstimateCreateRequest>> violations = VALIDATOR.validate(
			treatment(false, null, RemovalType.DIFFERENT_SALON, List.of()));

		assertEquals(1, violations.size());
		assertEquals("removalItemsPresent", violations.iterator().next().getPropertyPath().toString());
	}

	// 연장 개수는 1~10만 받는지 확인합니다.
	@Test
	void rejectsExtensionCountOutOfRange() {
		assertEquals(1, VALIDATOR.validate(treatment(true, 0, RemovalType.NONE, null)).size());
		assertEquals(1, VALIDATOR.validate(treatment(true, 11, RemovalType.NONE, null)).size());
	}

	// 연장 개수와 제거 항목(중복 선택)을 함께 보내면 통과하는지 확인합니다.
	@Test
	void acceptsExtensionCountAndRemovalItems() {
		assertTrue(VALIDATOR.validate(treatment(true, 10, RemovalType.SAME_SALON,
			List.of(RemovalItem.GEL, RemovalItem.EXTENSION))).isEmpty());
	}

	// 한 날짜에 떨어진 시간대를 여러 개 골라 희망 일정이 14개를 넘어도 통과하는지 확인합니다.
	@Test
	void acceptsMoreSlotsThanSelectableDates() {
		List<PreferredSlot> slots = IntStream.range(0, 14 * 12)
			.mapToObj(i -> PreferredSlot.range(LocalDate.of(2026, 12, 3).plusDays(i / 12),
				LocalTime.of(i % 12 * 2, 0), LocalTime.of(i % 12 * 2 + 1, 0)))
			.toList();

		assertTrue(VALIDATOR.validate(new EstimateCreateRequest(null, UPLOADED_KEY, EstimateRequestType.SINGLE, 3L, null,
			null, null, null, null, slots, false, null, RemovalType.NONE, null, null)).isEmpty());
	}

	private static EstimateCreateRequest treatment(boolean extension, Integer count, RemovalType removal,
			List<RemovalItem> items) {
		return new EstimateCreateRequest(null, UPLOADED_KEY, EstimateRequestType.SINGLE, 3L, null,
			null, null, null, null, SLOTS, extension, count, removal, items, null);
	}

	private static EstimateCreateRequest single(Long designId, String imageKey) {
		return new EstimateCreateRequest(designId, imageKey, EstimateRequestType.SINGLE, 3L, null,
			null, null, null, null, SLOTS, false, null, RemovalType.NONE, null, null);
	}

	private static EstimateCreateRequest region(Long designId, String imageKey) {
		return new EstimateCreateRequest(designId, imageKey, EstimateRequestType.REGION, null,
			List.of(21L), LAT, LNG, "강남역", 1.5, SLOTS, false, null, RemovalType.NONE, null, null);
	}
}
