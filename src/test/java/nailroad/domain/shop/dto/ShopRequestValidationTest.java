package nailroad.domain.shop.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import nailroad.domain.shop.dto.request.DesignerUpdateRequest;
import nailroad.domain.shop.dto.request.ShopRegistrationRequest;
import nailroad.domain.shop.dto.request.ShopUpdateRequest;
import nailroad.domain.shop.entity.Shop.ShopEvent;
import nailroad.domain.shop.enums.ShopEventDiscountType;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopRequestValidationTest {

	private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
	private static final Validator VALIDATOR = FACTORY.getValidator();

	@AfterAll
	static void close() {
		FACTORY.close();
	}

	// 은행명과 계좌번호는 필수이고, 계좌번호는 숫자만 허용하는지 확인한다.
	@Test
	void validatesPayoutAccount() {
		assertTrue(VALIDATOR.validate(registration("국민은행", "12345678901234")).isEmpty());
		assertFalse(VALIDATOR.validate(registration(" ", "12345678901234")).isEmpty());
		assertFalse(VALIDATOR.validate(registration(null, "12345678901234")).isEmpty());
		assertFalse(VALIDATOR.validate(registration("국민은행", null)).isEmpty());
		assertFalse(VALIDATOR.validate(registration("국민은행", "352-1222-")).isEmpty());
		assertFalse(VALIDATOR.validate(registration("국민은행", "1".repeat(21))).isEmpty());
	}

	// 예금주는 필수이고 30자까지 허용하는지 확인한다.
	@Test
	void validatesAccountHolder() {
		assertTrue(VALIDATOR.validate(holderAndName("민서네일", "가".repeat(30))).isEmpty());
		assertFalse(VALIDATOR.validate(holderAndName("민서네일", " ")).isEmpty());
		assertFalse(VALIDATOR.validate(holderAndName("민서네일", null)).isEmpty());
		assertFalse(VALIDATOR.validate(holderAndName("민서네일", "가".repeat(31))).isEmpty());
	}

	// 샵 이름은 30자까지 허용하는지 확인한다.
	@Test
	void limitsShopNameToThirtyCharacters() {
		assertTrue(VALIDATOR.validate(holderAndName("가".repeat(30), "김민서")).isEmpty());
		assertFalse(VALIDATOR.validate(holderAndName("가".repeat(31), "김민서")).isEmpty());
	}

	// 매장 연락처는 등록과 수정 모두 번호 종류와 상관없이 숫자와 하이픈 6~20자만 허용하는지 확인한다.
	@ParameterizedTest
	@CsvSource({
		"02-123-4567, true", "010-1234-5678, true", "080-123-4567, true", "0303-123-4567, true",
		"050712345678, true", "141234, true", "12345678901234567890, true",
		"12345, false", "123456789012345678901, false", "+82-2-123-4567, false", "02-123-4567 내선 3, false"
	})
	void validatesShopPhone(String shopPhone, boolean valid) {
		assertEquals(valid, VALIDATOR.validate(new ShopRegistrationRequest("민서네일", "010-0000-0000", shopPhone,
			"국민은행", "12345678901234", "김민서", "서울특별시 마포구 양화로 123", null)).isEmpty());
		assertEquals(valid, VALIDATOR.validate(
			new ShopUpdateRequest(shopPhone, null, null, null, null, null, null, null)).isEmpty());
	}

	private ShopRegistrationRequest registration(String bankName, String accountNumber) {
		return new ShopRegistrationRequest("민서네일", "010-0000-0000", "02-123-4567", bankName, accountNumber,
			"김민서", "서울특별시 마포구 양화로 123", null);
	}

	private ShopRegistrationRequest holderAndName(String shopName, String accountHolder) {
		return new ShopRegistrationRequest(shopName, "010-0000-0000", "02-123-4567", "국민은행", "12345678901234",
			accountHolder, "서울특별시 마포구 양화로 123", null);
	}

	// 퍼센트 할인은 100을 넘으면 거부하고, 금액 할인은 100을 넘어도 허용하는지 확인한다.
	@Test
	void validatesPercentDiscountRange() {
		assertFalse(VALIDATOR.validate(eventsOnly(new ShopEvent("첫방문 할인", ShopEventDiscountType.PERCENT, 101, null))).isEmpty());
		assertTrue(VALIDATOR.validate(eventsOnly(new ShopEvent("첫방문 할인", ShopEventDiscountType.PERCENT, 100, null))).isEmpty());
		assertTrue(VALIDATOR.validate(eventsOnly(new ShopEvent("수험생 할인", ShopEventDiscountType.AMOUNT, 5000, null))).isEmpty());
	}

	// 이벤트 상세 설명은 50자, 매장 소개는 200자를 넘으면 거부하는지 확인한다.
	@Test
	void rejectsTooLongTexts() {
		assertFalse(VALIDATOR.validate(eventsOnly(
			new ShopEvent("첫방문 할인", ShopEventDiscountType.PERCENT, 10, "가".repeat(51)))).isEmpty());
		assertFalse(VALIDATOR.validate(new ShopUpdateRequest(null, null, null, null, null,
			"가".repeat(201), null, null)).isEmpty());
		assertTrue(VALIDATOR.validate(new ShopUpdateRequest(null, null, null, null, null,
			"가".repeat(200), null, null)).isEmpty());
	}

	// 시술 메뉴명이 비었거나 가격이 음수이면 거부하는지 확인한다.
	@Test
	void rejectsInvalidPrices() {
		assertFalse(VALIDATOR.validate(pricesOnly(new ShopUpdateRequest.Price(" ", 10000))).isEmpty());
		assertFalse(VALIDATOR.validate(pricesOnly(new ShopUpdateRequest.Price("기본 젤네일", -1))).isEmpty());
		assertTrue(VALIDATOR.validate(pricesOnly(new ShopUpdateRequest.Price("기본 젤네일", 68000))).isEmpty());
	}

	// 디자이너 소개글은 50자를 넘거나 빈 특기가 있으면 거부하는지 확인한다.
	@Test
	void validatesDesignerTexts() {
		assertFalse(VALIDATOR.validate(new DesignerUpdateRequest(null, null, "가".repeat(51), null)).isEmpty());
		assertFalse(VALIDATOR.validate(new DesignerUpdateRequest(null, null, null, List.of("젤네일", " "))).isEmpty());
		assertTrue(VALIDATOR.validate(new DesignerUpdateRequest(null, null, "가".repeat(50), List.of("젤네일"))).isEmpty());
	}

	private ShopUpdateRequest eventsOnly(ShopEvent event) {
		return new ShopUpdateRequest(null, null, null, null, null, null, List.of(event), null);
	}

	private ShopUpdateRequest pricesOnly(ShopUpdateRequest.Price price) {
		return new ShopUpdateRequest(null, null, null, null, null, null, null, List.of(price));
	}
}
