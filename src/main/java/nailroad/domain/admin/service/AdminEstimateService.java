package nailroad.domain.admin.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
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
import nailroad.domain.estimate.repository.EstimateRepository;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 관리자가 모든 고객의 견적 요청을 상태별로 보고, 샵별 응답 현황을 확인한다. 고객 이름은 가리지 않는다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminEstimateService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;

	private final EstimateRepository estimateRepository;
	private final EstimateResponseRepository estimateResponseRepository;
	private final CloudFrontImageUrlService imageUrlService;
	private final Clock clock;

	/**
	 * 모든 고객의 견적을 최신순으로 본다. 상태 탭은 고객 견적 목록과 같은 견적 단위 상태로 거른다.
	 * 견적 목록(고객 포함), 샵 응답, 예약 여부 세 쿼리가 같은 시점의 데이터를 보도록 REPEATABLE_READ로 묶는다.
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public ListResponse getList(CustomerEstimateFilter filter, Long cursor, Integer size) {
		int pageSize = Objects.requireNonNullElse(size, DEFAULT_PAGE_SIZE);
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE || (cursor != null && cursor < 1)) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		LocalDateTime now = LocalDateTime.now(clock);
		Slice<Estimate> page = estimateRepository.findAdminPage(Objects.requireNonNullElse(cursor, Long.MAX_VALUE),
			now, Objects.requireNonNullElse(filter, CustomerEstimateFilter.ALL), PageRequest.ofSize(pageSize));

		List<Long> estimateIds = page.stream().map(Estimate::getId).toList();
		Map<Long, List<EstimateResponse>> responsesByEstimate = estimateIds.isEmpty() ? Map.of()
			: estimateResponseRepository.findAllWithShopByEstimateIds(estimateIds).stream()
				.collect(Collectors.groupingBy(response -> response.getEstimate().getId()));
		Set<Long> reservedIds = estimateRepository.findReservedIds(estimateIds);

		List<Item> items = page.stream()
			.map(estimate -> toItem(estimate, responsesByEstimate.getOrDefault(estimate.getId(), List.of()),
				reservedIds.contains(estimate.getId()), now))
			.toList();
		Long nextCursor = page.hasNext() ? items.getLast().estimateId() : null;
		return new ListResponse(items, pageSize, page.hasNext(), nextCursor);
	}

	/** 응답한 샵 수는 상세의 응답 상태가 응답 완료나 시술 불가인 샵 수와 같다. */
	private static Item toItem(Estimate estimate, List<EstimateResponse> responses, boolean reserved,
			LocalDateTime now) {
		int answered = (int) responses.stream()
			.map(response -> answerStatus(response, now))
			.filter(status -> status == AnswerStatus.ANSWERED || status == AnswerStatus.DECLINED)
			.count();
		return new Item(estimate.getId(), estimate.getUser().getName(), estimate.getCreatedAt(),
			CustomerEstimateStatus.of(reserved, responses, now), answered, responses.size());
	}

	public Detail getDetail(Long estimateId) {
		Estimate estimate = estimateRepository.findById(estimateId)
			.orElseThrow(() -> new CustomException(EstimateErrorCode.NOT_FOUND));
		LocalDateTime now = LocalDateTime.now(clock);
		List<EstimateResponse> responses = estimateResponseRepository.findAllWithShopByEstimateId(estimateId);
		boolean reserved = estimateRepository.findReservedIds(List.of(estimateId)).contains(estimateId);

		return new Detail(
			estimate.getId(),
			CustomerEstimateStatus.of(reserved, responses, now),
			imageUrlService.readUrl(estimate.getEstimateImageUrl()),
			estimate.getUser().getName(),
			estimate.getCreatedAt(),
			region(estimate, responses),
			estimate.getExtensionRequired(),
			estimate.getExtensionCount(),
			estimate.getRemovalType(),
			estimate.getRemovalItems(),
			estimate.getPreferredSlots().stream().map(PreferredSlot::date).distinct().sorted().toList(),
			responses.stream()
				.map(response -> new ShopAnswer(response.getShop().getShopName(), answerStatus(response, now),
					response.getPrice(), response.getDurationTimes()))
				.toList()
		);
	}

	/**
	 * 견적서를 보냈으면 응답 완료, 거절했으면 시술 불가, 만료 전 대기면 응답 대기, 답하지 않은 채 끝났으면 만료다.
	 * 가격은 견적서를 보낼 때만 채워지므로, 이후 만료되거나 자동 종료돼도 응답 완료로 본다.
	 */
	private static AnswerStatus answerStatus(EstimateResponse response, LocalDateTime now) {
		if (response.getPrice() != null) {
			return AnswerStatus.ANSWERED;
		}
		if (response.getStatus() == EstimateResponseStatus.DECLINED) {
			return AnswerStatus.DECLINED;
		}
		if (response.getStatus() == EstimateResponseStatus.PENDING && response.getExpiresAt() != null
				&& response.getExpiresAt().isAfter(now)) {
			return AnswerStatus.PENDING;
		}
		return AnswerStatus.EXPIRED;
	}

	/** 지역 요청은 고객이 고른 지역, 지정샵 요청은 요청한 샵 이름이다. */
	private static String region(Estimate estimate, List<EstimateResponse> responses) {
		if (estimate.getRequestType() == EstimateRequestType.SINGLE) {
			return responses.isEmpty() ? null : responses.getFirst().getShop().getShopName();
		}
		return estimate.getSelectedLocation();
	}
}
