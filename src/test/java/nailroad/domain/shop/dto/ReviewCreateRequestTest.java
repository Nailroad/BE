package nailroad.domain.shop.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Collections;
import java.util.List;
import nailroad.domain.shop.dto.request.ReviewCreateRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class ReviewCreateRequestTest {

	private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
	private static final Validator VALIDATOR = FACTORY.getValidator();

	@AfterAll
	static void close() {
		FACTORY.close();
	}

	// 별점 1~5와 100자 이하 후기, 사진 5장 이하면 통과하는지 확인합니다.
	@Test
	void acceptsValidReview() {
		assertTrue(VALIDATOR.validate(new ReviewCreateRequest(1, "가".repeat(100), Collections.nCopies(5, "k"))).isEmpty());
		assertTrue(VALIDATOR.validate(new ReviewCreateRequest(5, "좋아요", null)).isEmpty());
	}

	// 별점이 없거나 1~5를 벗어나면 거절하는지 확인합니다.
	@Test
	void rejectsInvalidRating() {
		for (Integer rating : new Integer[] {null, 0, 6}) {
			assertEquals(1, VALIDATOR.validate(new ReviewCreateRequest(rating, "좋아요", null)).size());
		}
	}

	// 후기가 비어 있거나 100자를 넘으면 거절하는지 확인합니다.
	@Test
	void rejectsInvalidContent() {
		for (String content : new String[] {null, " ", "가".repeat(101)}) {
			assertEquals(1, VALIDATOR.validate(new ReviewCreateRequest(5, content, null)).size());
		}
	}

	// 사진이 5장을 넘으면 거절하는지 확인합니다.
	@Test
	void rejectsMoreThanFiveImages() {
		assertEquals(1, VALIDATOR.validate(new ReviewCreateRequest(5, "좋아요", Collections.nCopies(6, "k"))).size());
	}
}
