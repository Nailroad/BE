package nailroad.domain.estimate.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import nailroad.domain.estimate.code.EstimateErrorCode;
import nailroad.domain.estimate.dto.CustomerEstimateDetailResponse;
import nailroad.domain.estimate.dto.CustomerEstimateListResponse;
import nailroad.domain.estimate.dto.CustomerEstimateDetailResponse.Proposal;
import nailroad.domain.estimate.dto.CustomerEstimateDetailResponse.Schedule;
import nailroad.domain.estimate.dto.CustomerEstimateDetailResponse.ShopAnswer;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.CustomerEstimateFilter;
import nailroad.domain.estimate.enums.CustomerEstimateStatus;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.repository.EstimateRepository;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.estimate.repository.EstimateScheduleRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.entity.Shop;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 고객이 자기 견적 요청과 샵별 답변을 본다. 견적 알림(견적 도착·시술 불가)의 targetId가 이 견적 ID다.
 * 견적서의 예약 가능 일정 ID와 시작 가능 시각, 시술 불가 사유를 여기서 받아 예약 신청이나 다른 샵 선택으로 이어간다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CustomerEstimateQueryService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;

	private final EstimateRepository estimateRepository;
	private final EstimateResponseRepository estimateResponseRepository;
	private final EstimateScheduleRepository estimateScheduleRepository;
	private final CloudFrontImageUrlService imageUrlService;
	private final Clock clock;

	/**
	 * 내가 보낸 견적 요청을 최신순으로 본다. 상태 탭은 견적 단위 상태로 거른다.
	 * 쿼리는 견적 목록, 페이지 견적들의 샵 응답, 예약 여부 세 번으로 견적 수와 상관없이 고정이다.
	 * 세 쿼리가 같은 시점의 데이터를 보도록 REPEATABLE_READ로 묶는다. 그 사이에 견적서가 도착하거나 예약이 생겨도
	 * 항목이 걸린 탭과 내려주는 상태가 어긋나지 않는다.
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public CustomerEstimateListResponse getMyEstimates(Long userId, CustomerEstimateFilter filter, Long cursor,
			Integer size) {
		int pageSize = Objects.requireNonNullElse(size, DEFAULT_PAGE_SIZE);
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE || (cursor != null && cursor < 1)) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		LocalDateTime now = LocalDateTime.now(clock);
		Slice<Estimate> page = estimateRepository.findCustomerPage(userId,
			Objects.requireNonNullElse(cursor, Long.MAX_VALUE), now,
			Objects.requireNonNullElse(filter, CustomerEstimateFilter.ALL), PageRequest.ofSize(pageSize));

		List<Long> estimateIds = page.stream().map(Estimate::getId).toList();
		Map<Long, List<EstimateResponse>> responsesByEstimate = estimateIds.isEmpty() ? Map.of()
			: estimateResponseRepository.findAllWithShopByEstimateIds(estimateIds).stream()
				.collect(Collectors.groupingBy(response -> response.getEstimate().getId()));
		Set<Long> reservedIds = estimateRepository.findReservedIds(estimateIds);

		List<CustomerEstimateListResponse.Item> items = page.stream()
			.map(estimate -> toItem(estimate, responsesByEstimate.getOrDefault(estimate.getId(), List.of()),
				reservedIds.contains(estimate.getId()), now))
			.toList();
		Long nextCursor = page.hasNext() ? items.getLast().estimateId() : null;
		return new CustomerEstimateListResponse(items, pageSize, page.hasNext(), nextCursor);
	}

	private CustomerEstimateListResponse.Item toItem(Estimate estimate, List<EstimateResponse> responses,
			boolean reserved, LocalDateTime now) {
		return new CustomerEstimateListResponse.Item(
			estimate.getId(),
			CustomerEstimateStatus.of(reserved, responses, now),
			imageUrlService.readUrl(estimate.getEstimateImageUrl()),
			estimate.getRequestType(),
			estimate.getSelectedLocation(),
			estimate.getRadiusKm(),
			singleShopName(estimate, responses),
			responses.size(),
			(int) responses.stream().filter(CustomerEstimateQueryService::hasProposal).count(),
			estimate.getPreferredSlots().stream().map(PreferredSlot::date).distinct().sorted().toList(),
			estimate.getCreatedAt()
		);
	}

	/** 가격은 견적서를 보낼 때만 채워지므로, 가격이 있으면 견적서를 보낸 응답이다. 이후 만료·자동 종료돼도 남는다. */
	private static boolean hasProposal(EstimateResponse response) {
		return response.getPrice() != null;
	}

	/** 지정샵 요청은 샵 하나에만 보내므로 그 샵 이름을, 여러 샵 요청이면 null을 준다. */
	private static String singleShopName(Estimate estimate, List<EstimateResponse> responses) {
		if (estimate.getRequestType() != EstimateRequestType.SINGLE || responses.isEmpty()) {
			return null;
		}
		return responses.getFirst().getShop().getShopName();
	}

	/** 내 견적이 아니면 있는지도 드러내지 않도록 없는 견적과 같은 404로 답한다. */
	public CustomerEstimateDetailResponse getMyEstimate(Long userId, Long estimateId) {
		Estimate estimate = estimateRepository.findById(estimateId)
			.filter(found -> userId.equals(found.getUser().getId()))
			.orElseThrow(() -> new CustomException(EstimateErrorCode.NOT_FOUND));
		LocalDateTime now = LocalDateTime.now(clock);

		List<EstimateResponse> responses = estimateResponseRepository.findAllWithShopByEstimateId(estimateId);
		List<Long> proposedIds = responses.stream()
			.filter(CustomerEstimateQueryService::hasProposal)
			.map(EstimateResponse::getId)
			.toList();
		Map<Long, List<EstimateSchedule>> schedulesByResponse = proposedIds.isEmpty() ? Map.of()
			: estimateScheduleRepository.findAllWithDesignerByResponseIds(proposedIds).stream()
				.collect(Collectors.groupingBy(schedule -> schedule.getEstimateResponse().getId()));

		boolean reserved = estimateRepository.findReservedIds(List.of(estimateId)).contains(estimateId);

		return new CustomerEstimateDetailResponse(
			estimate.getId(),
			CustomerEstimateStatus.of(reserved, responses, now),
			imageUrlService.readUrl(estimate.getEstimateImageUrl()),
			estimate.getRequestType(),
			estimate.getSelectedLocation(),
			estimate.getRadiusKm(),
			singleShopName(estimate, responses),
			estimate.getExtensionRequired(),
			estimate.getExtensionCount(),
			estimate.getRemovalType(),
			estimate.getRemovalItems(),
			estimate.getCustomerRequest(),
			estimate.getPreferredSlots().stream().sorted(Comparator.comparing(PreferredSlot::date)).toList(),
			estimate.getCreatedAt(),
			responses.stream()
				.map(response -> toAnswer(response, schedulesByResponse.getOrDefault(response.getId(), List.of()), now))
				.toList()
		);
	}

	private ShopAnswer toAnswer(EstimateResponse response, List<EstimateSchedule> schedules, LocalDateTime now) {
		Shop shop = response.getShop();
		List<String> images = shop.getShopImage();
		return new ShopAnswer(
			response.getId(),
			shop.getId(),
			shop.getShopName(),
			images.isEmpty() ? null : imageUrlService.readUrl(images.getFirst()),
			EstimateQueryService.displayStatus(response.getStatus(), response.getExpiresAt(), now),
			response.getExpiresAt(),
			response.getDeclineReason(),
			toProposal(response, schedules, now)
		);
	}

	/** 가격은 견적서를 보낼 때만 채워지므로, 가격이 없으면 아직 보낸 견적서가 없다. */
	private Proposal toProposal(EstimateResponse response, List<EstimateSchedule> schedules, LocalDateTime now) {
		if (response.getPrice() == null) {
			return null;
		}
		int duration = response.getDurationTimes();
		boolean reservable = EstimateQueryService.displayStatus(response.getStatus(), response.getExpiresAt(), now)
			== EstimateResponseStatus.PROPOSED;
		return new Proposal(response.getPrice(), response.getShop().firstVisitPrice(response.getPrice()), duration,
			response.getShopNote(), response.getRespondedAt(),
			schedules.stream()
				.map(schedule -> new Schedule(
					schedule.getId(),
					schedule.getStartsAt().toLocalDate(),
					schedule.getTimeType(),
					schedule.getStartsAt().toLocalTime(),
					schedule.getEndsAt().toLocalTime(),
					schedule.getDesigner().getId(),
					schedule.getDesigner().getName(),
					startTimes(schedule, duration, reservable, now)))
				.toList());
	}

	/**
	 * 지금 예약 신청에 쓸 수 있는 시작 시각. 일정 자체(날짜·시간·디자이너)는 이력으로 그대로 보여주되,
	 * 신청하면 거절될 시각은 내려주지 않는다.
	 * <ul>
	 *   <li>견적서가 만료됐으면(답변 후 24시간 경과) 모든 일정이 빈 목록</li>
	 *   <li>오늘이나 지난 날짜 일정은 빈 목록. 당일 예약은 전화로만 받아 예약 신청에서 거절된다.</li>
	 * </ul>
	 */
	private static List<LocalTime> startTimes(EstimateSchedule schedule, int duration, boolean reservable,
			LocalDateTime now) {
		if (!reservable || !schedule.getStartsAt().toLocalDate().isAfter(now.toLocalDate())) {
			return List.of();
		}
		return schedule.startTimes(duration).stream().map(LocalDateTime::toLocalTime).toList();
	}
}
