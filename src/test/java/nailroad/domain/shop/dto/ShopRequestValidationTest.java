package nailroad.domain.shop.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import nailroad.domain.shop.dto.request.DesignerUpdateRequest;
import nailroad.domain.shop.dto.request.ShopUpdateRequest;
import nailroad.domain.shop.entity.Shop.ShopEvent;
import nailroad.domain.shop.enums.ShopEventDiscountType;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopRequestValidationTest {

	private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
	private static final Validator VALIDATOR = FACTORY.getValidator();

	@AfterAll
	static void close() {
		FACTORY.close();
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
