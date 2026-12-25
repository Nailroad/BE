package nailroad.domain.admin.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import nailroad.domain.admin.dto.response.AdminEstimateQueryResponse.AnswerStatus;
import nailroad.domain.admin.dto.response.AdminEstimateQueryResponse.Detail;
import nailroad.domain.admin.dto.response.AdminEstimateQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminEstimateQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.AdminEstimateQueryResponse.ShopAnswer;
import nailroad.domain.estimate.code.EstimateErrorCode;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.CustomerEstimateFilter;
import nailroad.domain.estimate.enums.CustomerEstimateStatus;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.repository.EstimateRepository;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

class AdminEstimateServiceTest {

	/** 2026-12-01 (화) 15:00 */
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 15, 0);
	private static final LocalDateTime CREATED_AT = NOW.minusHours(3);
	private static final LocalDate THU = NOW.toLocalDate().plusDays(2);

	private final EstimateRepository estimateRepository = mock(EstimateRepository.class);
	private final EstimateResponseRepository responseRepository = mock(EstimateResponseRepository.class);
	private final Clock clock = Clock.fixed(NOW.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
	private final AdminEstimateService service = new AdminEstimateService(estimateRepository, responseRepository,
		new CloudFrontImageUrlService("https://cdn.example.com"), clock);

	// 목록 항목에 고객 이름(가리지 않음), 요청일, 견적 상태, 응답 현황을 담고 다음 페이지 cursor를 주는지 확인합니다.
	// 응답한 샵은 견적서를 보냈거나(이후 만료돼도) 시술 불가로 답한 샵만 셉니다. 답하지 않은 채 만료되거나 자동 종료된 샵은 빼고 셉니다.
	@Test
	void listsEstimatesWithCustomerAndAnswerCounts() {
		Estimate estimate = estimate(101L, EstimateRequestType.REGION, "서대문구");
		EstimateResponse proposed = proposed(estimate, shop(21L, "네일로드"), NOW.plusHours(20));
		EstimateResponse expiredProposal = proposed(estimate, shop(22L, "손끝"), NOW.minusHours(1));
		EstimateResponse declined = pending(estimate, shop(23L, "다른샵"), NOW.plusHours(20));
		declined.decline("어려워요", NOW.minusHours(2));
		EstimateResponse waiting = pending(estimate, shop(24L, "오늘네일"), NOW.plusHours(20));
		EstimateResponse unanswered = pending(estimate, shop(25L, "봄네일"), NOW.minusHours(1));
		EstimateResponse autoClosed = pending(estimate, shop(26L, "다른샵"), NOW.plusHours(20));
		ReflectionTestUtils.setField(autoClosed, "status", EstimateResponseStatus.AUTO_CLOSED);
		when(estimateRepository.findAdminPage(Long.MAX_VALUE, NOW, CustomerEstimateFilter.ARRIVED,
			PageRequest.ofSize(20))).thenReturn(new SliceImpl<>(List.of(estimate), PageRequest.ofSize(20), true));
		when(responseRepository.findAllWithShopByEstimateIds(List.of(101L)))
			.thenReturn(List.of(proposed, expiredProposal, declined, waiting, unanswered, autoClosed));

		ListResponse response = service.getList(CustomerEstimateFilter.ARRIVED, null, null);

		assertEquals(List.of(new Item(101L, "김민지", CREATED_AT, CustomerEstimateStatus.ARRIVED, 3, 6)),
			response.items());
		assertEquals(20, response.size());
		assertTrue(response.hasNext());
		assertEquals(101L, response.nextCursor());
	}

	// 상태를 보내지 않으면 모든 상태를, 받은 cursor보다 작은 ID부터 받은 크기만큼 조회하고, 예약이 있으면 예약 완료로 주는지 확인합니다.
	@Test
	void pagesFromTheGivenCursorAndShowsReservedStatus() {
		Estimate estimate = estimate(49L, EstimateRequestType.SINGLE, null);
		when(estimateRepository.findAdminPage(50L, NOW, CustomerEstimateFilter.ALL, PageRequest.ofSize(5)))
			.thenReturn(new SliceImpl<>(List.of(estimate), PageRequest.ofSize(5), false));
		when(responseRepository.findAllWithShopByEstimateIds(List.of(49L)))
			.thenReturn(List.of(pending(estimate, shop(21L, "손샘물"), NOW.plusHours(20))));
		when(estimateRepository.findReservedIds(List.of(49L))).thenReturn(Set.of(49L));

		ListResponse response = service.getList(null, 50L, 5);

		assertEquals(CustomerEstimateStatus.RESERVED, response.items().getFirst().status());
		assertEquals(5, response.size());
		assertFalse(response.hasNext());
		assertNull(response.nextCursor());
	}

	// 견적이 없으면 응답을 조회하지 않고 빈 목록을 주는지 확인합니다.
	@Test
	void returnsEmptyListWithoutLoadingResponses() {
		when(estimateRepository.findAdminPage(Long.MAX_VALUE, NOW, CustomerEstimateFilter.CLOSED,
			PageRequest.ofSize(20))).thenReturn(new SliceImpl<>(List.of(), PageRequest.ofSize(20), false));

		assertEquals(List.of(), service.getList(CustomerEstimateFilter.CLOSED, null, null).items());
		verify(responseRepository, never()).findAllWithShopByEstimateIds(anyCollection());
	}

	// 페이지 크기가 1~100을 벗어나거나 cursor가 1보다 작으면 조회하지 않고 400을 내는지 확인합니다.
	@ParameterizedTest
	@CsvSource(value = {"null, 0", "null, 101", "0, 20"}, nullValues = "null")
	void rejectsInvalidPageRequest(Long cursor, Integer size) {
		CustomException exception = assertThrows(CustomException.class, () -> service.getList(null, cursor, size));

		assertEquals(GlobalErrorCode.BAD_REQUEST, exception.getErrorCode());
		verifyNoInteractions(estimateRepository, responseRepository);
	}

	// 목록 조회의 세 쿼리(견적, 응답, 예약)가 같은 시점의 데이터를 보도록 REPEATABLE_READ로 묶였는지 확인합니다.
	@Test
	void readsTheListInOneSnapshot() throws NoSuchMethodException {
		Transactional transactional = AdminEstimateService.class.getMethod("getList", CustomerEstimateFilter.class,
			Long.class, Integer.class).getAnnotation(Transactional.class);

		assertEquals(Isolation.REPEATABLE_READ, transactional.isolation());
		assertTrue(transactional.readOnly());
	}

	// 상세에 견적 정보와, 샵마다 응답 상태와 제안 금액, 소요 시간을 담는지 확인합니다.
	// 견적서를 보낸 샵은 이후 만료돼도 응답 완료이고, 답하지 않은 채 만료되거나 자동 종료된 샵은 만료입니다.
	@Test
	void showsEstimateAndEveryShopsAnswer() {
		Estimate estimate = estimate(101L, EstimateRequestType.REGION, "서대문구");
		EstimateResponse proposed = proposed(estimate, shop(21L, "네일로드"), NOW.minusHours(1));
		EstimateResponse declined = pending(estimate, shop(22L, "손끝"), NOW.plusHours(20));
		declined.decline("어려워요", NOW.minusHours(2));
		EstimateResponse waiting = pending(estimate, shop(23L, "오늘네일"), NOW.plusHours(20));
		EstimateResponse unanswered = pending(estimate, shop(24L, "봄네일"), NOW.minusMinutes(1));
		EstimateResponse autoClosed = pending(estimate, shop(25L, "다른샵"), NOW.plusHours(20));
		ReflectionTestUtils.setField(autoClosed, "status", EstimateResponseStatus.AUTO_CLOSED);
		when(estimateRepository.findById(101L)).thenReturn(Optional.of(estimate));
		when(responseRepository.findAllWithShopByEstimateId(101L))
			.thenReturn(List.of(proposed, declined, waiting, unanswered, autoClosed));

		Detail detail = service.getDetail(101L);

		assertEquals(new Detail(101L, CustomerEstimateStatus.REQUESTED, "https://cdn.example.com/estimates/7/a.jpg",
			"김민지", CREATED_AT, "서대문구", true, 3, RemovalType.SAME_SALON, List.of(RemovalItem.GEL), List.of(THU, THU.plusDays(1)), List.of(
				new ShopAnswer("네일로드", AnswerStatus.ANSWERED, 68000, 90),
				new ShopAnswer("손끝", AnswerStatus.DECLINED, null, null),
				new ShopAnswer("오늘네일", AnswerStatus.PENDING, null, null),
				new ShopAnswer("봄네일", AnswerStatus.EXPIRED, null, null),
				new ShopAnswer("다른샵", AnswerStatus.EXPIRED, null, null))), detail);
	}

	// 지정샵 요청은 희망 지역 대신 요청한 샵 이름을 주는지 확인합니다.
	@Test
	void showsShopNameAsRegionOfSingleRequest() {
		Estimate estimate = estimate(102L, EstimateRequestType.SINGLE, null);
		when(estimateRepository.findById(102L)).thenReturn(Optional.of(estimate));
		when(responseRepository.findAllWithShopByEstimateId(102L))
			.thenReturn(List.of(pending(estimate, shop(21L, "손샘물"), NOW.plusHours(20))));

		assertEquals("손샘물", service.getDetail(102L).region());
	}

	// 없는 견적이면 404를 내는지 확인합니다.
	@Test
	void refusesUnknownEstimate() {
		when(estimateRepository.findById(999L)).thenReturn(Optional.empty());

		CustomException exception = assertThrows(CustomException.class, () -> service.getDetail(999L));

		assertEquals(EstimateErrorCode.NOT_FOUND, exception.getErrorCode());
	}

	private static Estimate estimate(long id, EstimateRequestType type, String location) {
		User customer = User.builder().authProvider(AuthProvider.KAKAO).providerUserId("customer").name("김민지").build();
		Estimate estimate = Estimate.builder().user(customer).estimateImageUrl("estimates/7/a.jpg").requestType(type)
			.preferredSlots(List.of(PreferredSlot.anyTime(THU.plusDays(1)), PreferredSlot.anyTime(THU),
				PreferredSlot.anyTime(THU.plusDays(1))))
			.expiresAt(NOW.plusHours(20)).extensionRequired(true).extensionCount(3).removalType(RemovalType.SAME_SALON)
			.removalItems(List.of(RemovalItem.GEL))
			.selectedLocation(location).build();
		ReflectionTestUtils.setField(estimate, "id", id);
		ReflectionTestUtils.setField(estimate, "createdAt", CREATED_AT);
		return estimate;
	}

	private static EstimateResponse pending(Estimate estimate, Shop shop, LocalDateTime expiresAt) {
		return EstimateResponse.builder().estimate(estimate).shop(shop).status(EstimateResponseStatus.PENDING)
			.expiresAt(expiresAt).build();
	}

	/** 견적서를 보낸 응답. expiresAt이 지금보다 앞이면 견적서가 만료된 상태다. */
	private static EstimateResponse proposed(Estimate estimate, Shop shop, LocalDateTime expiresAt) {
		EstimateResponse response = pending(estimate, shop, NOW.plusHours(20));
		response.propose(68000, 90, null, NOW.minusDays(1));
		ReflectionTestUtils.setField(response, "expiresAt", expiresAt);
		return response;
	}

	private static Shop shop(long id, String name) {
		Shop shop = Shop.builder().shopName(name).build();
		ReflectionTestUtils.setField(shop, "id", id);
		return shop;
	}
}
