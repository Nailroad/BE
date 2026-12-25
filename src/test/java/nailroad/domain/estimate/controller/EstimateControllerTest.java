package nailroad.domain.estimate.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.estimate.dto.CustomerEstimateDetailResponse;
import nailroad.domain.estimate.dto.CustomerEstimateListResponse;
import nailroad.domain.estimate.dto.EstimateCandidateShopResponse;
import nailroad.domain.estimate.dto.EstimateCreateRequest;
import nailroad.domain.estimate.dto.EstimateCreateResponse;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.CustomerEstimateFilter;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.service.CustomerEstimateQueryService;
import nailroad.domain.estimate.service.EstimateCandidateService;
import nailroad.domain.estimate.service.EstimateService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import org.junit.jupiter.api.Test;

class EstimateControllerTest {

	private static final EstimateCreateRequest REQUEST = new EstimateCreateRequest(12L, null,
		EstimateRequestType.SINGLE, 3L, null, null, null, null, null,
		List.of(PreferredSlot.anyTime(LocalDate.of(2026, 12, 2))), false, null, RemovalType.NONE, null, null);

	private final EstimateService service = mock(EstimateService.class);
	private final EstimateCandidateService candidateService = mock(EstimateCandidateService.class);
	private final CustomerEstimateQueryService customerQueryService = mock(CustomerEstimateQueryService.class);
	private final EstimateController controller = new EstimateController(service, candidateService,
		customerQueryService);
	private final User user = mock(User.class);

	// 인증된 사용자 ID로 견적 등록을 요청하고 생성 응답을 돌려주는지 확인합니다.
	@Test
	void createsEstimateForAuthenticatedUser() {
		EstimateCreateResponse created = new EstimateCreateResponse(100L, LocalDateTime.of(2026, 12, 2, 15, 0), 1);
		when(user.getId()).thenReturn(7L);
		when(service.create(7L, REQUEST)).thenReturn(created);

		ApiResponse<EstimateCreateResponse> response = controller.create(user, REQUEST);

		assertSame(created, response.getResult());
	}

	// 인증된 사용자가 없으면 등록하지 않고 인증 오류를 반환하는지 확인합니다.
	@Test
	void requiresAuthentication() {
		CustomException exception = assertThrows(CustomException.class, () -> controller.create(null, REQUEST));

		assertEquals(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
		verifyNoInteractions(service);
	}

	// 후보 샵 조회도 인증된 사용자 ID로 요청하고, 인증이 없으면 조회하지 않는지 확인합니다.
	@Test
	void findsCandidateShopsForAuthenticatedUserOnly() {
		EstimateCandidateShopResponse candidates = new EstimateCandidateShopResponse(List.of());
		BigDecimal lat = new BigDecimal("37.4979000");
		BigDecimal lng = new BigDecimal("127.0276000");
		when(user.getId()).thenReturn(7L);
		when(candidateService.findCandidates(7L, lat, lng, 1.5)).thenReturn(candidates);

		assertSame(candidates, controller.findCandidateShops(user, lat, lng, 1.5).getResult());

		CustomException exception = assertThrows(CustomException.class,
			() -> controller.findCandidateShops(null, lat, lng, 1.5));
		assertEquals(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
	}

	// 내 견적 상세는 인증된 사용자 ID로 조회하고, 인증이 없으면 조회하지 않는지 확인합니다.
	@Test
	void findsMyEstimateForAuthenticatedUserOnly() {
		CustomerEstimateDetailResponse detail = mock(CustomerEstimateDetailResponse.class);
		when(user.getId()).thenReturn(7L);
		when(customerQueryService.getMyEstimate(7L, 100L)).thenReturn(detail);

		assertSame(detail, controller.getMyEstimate(user, 100L).getResult());

		CustomException exception = assertThrows(CustomException.class, () -> controller.getMyEstimate(null, 100L));
		assertEquals(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
	}

	// 내 견적 목록은 인증된 사용자 ID와 탭·cursor·size로 조회하고, 인증이 없으면 조회하지 않는지 확인합니다.
	@Test
	void listsMyEstimatesForAuthenticatedUserOnly() {
		CustomerEstimateListResponse list = new CustomerEstimateListResponse(List.of(), 10, false, null);
		when(user.getId()).thenReturn(7L);
		when(customerQueryService.getMyEstimates(7L, CustomerEstimateFilter.ARRIVED, 50L, 10)).thenReturn(list);

		assertSame(list, controller.getMyEstimates(user, CustomerEstimateFilter.ARRIVED, 50L, 10).getResult());

		CustomException exception = assertThrows(CustomException.class,
			() -> controller.getMyEstimates(null, null, null, null));
		assertEquals(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
	}
}
