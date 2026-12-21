package nailroad.domain.estimate.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import nailroad.domain.estimate.dto.EstimateDeclineRequest;
import nailroad.domain.estimate.dto.EstimateProposalRequest;
import nailroad.domain.estimate.dto.ShopEstimateDetailResponse;
import nailroad.domain.estimate.dto.ShopEstimateListResponse;
import nailroad.domain.estimate.enums.EstimateListFilter;
import nailroad.domain.estimate.service.EstimateAnswerService;
import nailroad.domain.estimate.service.EstimateQueryService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import org.junit.jupiter.api.Test;

class ShopEstimateControllerTest {

	private final EstimateQueryService service = mock(EstimateQueryService.class);
	private final EstimateAnswerService answerService = mock(EstimateAnswerService.class);
	private final ShopEstimateController controller = new ShopEstimateController(service, answerService);
	private final User user = mock(User.class);

	// 인증된 사용자 ID와 쿼리 파라미터로 샵 견적 목록을 조회하는지 확인합니다.
	@Test
	void listsEstimatesForAuthenticatedUser() {
		ShopEstimateListResponse list = new ShopEstimateListResponse(List.of(), 20, false, null);
		when(user.getId()).thenReturn(8L);
		when(service.getShopEstimates(8L, 3L, EstimateListFilter.PENDING, 50L, 20)).thenReturn(list);

		ApiResponse<ShopEstimateListResponse> response = controller.getList(user, 3L, EstimateListFilter.PENDING,
			50L, 20);

		assertSame(list, response.getResult());
	}

	// 인증된 사용자가 없으면 조회하지 않고 인증 오류를 반환하는지 확인합니다.
	@Test
	void requiresAuthentication() {
		CustomException exception = assertThrows(CustomException.class,
			() -> controller.getList(null, 3L, null, null, null));

		assertEquals(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
		verifyNoInteractions(service);
	}

	// 인증된 사용자 ID와 경로의 샵·견적 응답 ID로 상세를 조회하는지 확인합니다.
	@Test
	void getsDetailForAuthenticatedUser() {
		ShopEstimateDetailResponse detail = mock(ShopEstimateDetailResponse.class);
		when(user.getId()).thenReturn(8L);
		when(service.getShopEstimate(8L, 3L, 11L)).thenReturn(detail);

		ApiResponse<ShopEstimateDetailResponse> response = controller.getDetail(user, 3L, 11L);

		assertSame(detail, response.getResult());
	}

	// 인증된 사용자가 없으면 상세를 조회하지 않고 인증 오류를 반환하는지 확인합니다.
	@Test
	void detailRequiresAuthentication() {
		CustomException exception = assertThrows(CustomException.class, () -> controller.getDetail(null, 3L, 11L));

		assertEquals(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
		verifyNoInteractions(service);
	}

	// 인증된 사용자 ID와 경로의 ID, 요청 본문으로 견적서를 보내는지 확인합니다.
	@Test
	void proposesForAuthenticatedUser() {
		EstimateProposalRequest request = new EstimateProposalRequest(68000, 90, List.of());
		when(user.getId()).thenReturn(8L);

		controller.propose(user, 3L, 11L, request);

		verify(answerService).propose(8L, 3L, 11L, request);
	}

	// 인증된 사용자 ID와 사유로 시술 불가 처리하는지 확인합니다.
	@Test
	void declinesForAuthenticatedUser() {
		when(user.getId()).thenReturn(8L);

		controller.decline(user, 3L, 11L, new EstimateDeclineRequest("디자인 시술이 어려워요"));

		verify(answerService).decline(8L, 3L, 11L, "디자인 시술이 어려워요");
	}

	// 인증된 사용자가 없으면 견적 전달·시술 불가를 처리하지 않고 인증 오류를 반환하는지 확인합니다.
	@Test
	void answersRequireAuthentication() {
		assertEquals(GlobalErrorCode.UNAUTHORIZED, assertThrows(CustomException.class,
			() -> controller.propose(null, 3L, 11L, new EstimateProposalRequest(68000, 90, List.of()))).getErrorCode());
		assertEquals(GlobalErrorCode.UNAUTHORIZED, assertThrows(CustomException.class,
			() -> controller.decline(null, 3L, 11L, new EstimateDeclineRequest("사유"))).getErrorCode());
		verifyNoInteractions(answerService);
	}
}
