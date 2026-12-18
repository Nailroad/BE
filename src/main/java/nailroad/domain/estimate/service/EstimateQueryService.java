package nailroad.domain.estimate.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import nailroad.domain.estimate.code.EstimateErrorCode;
import nailroad.domain.estimate.dto.ShopEstimateDetailResponse;
import nailroad.domain.estimate.dto.ShopEstimateDetailResponse.Proposal;
import nailroad.domain.estimate.dto.ShopEstimateDetailResponse.Schedule;
import nailroad.domain.estimate.dto.ShopEstimateListResponse;
import nailroad.domain.estimate.dto.ShopEstimateListResponse.Item;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.EstimateListFilter;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.estimate.repository.EstimateScheduleRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EstimateQueryService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;
	private static final String MASK = "**";

	private final EstimateResponseRepository estimateResponseRepository;
	private final EstimateScheduleRepository estimateScheduleRepository;
	private final ShopRepository shopRepository;
	private final CloudFrontImageUrlService imageUrlService;
	private final Clock clock;

	/** 사장님이 자기 샵에 들어온 견적 요청을 최신순으로 본다. */
	public ShopEstimateListResponse getShopEstimates(Long userId, Long shopId, EstimateListFilter filter,
			Long cursor, Integer size) {
		int pageSize = Objects.requireNonNullElse(size, DEFAULT_PAGE_SIZE);
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE || (cursor != null && cursor < 1)) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		requireOwner(userId, shopId);

		LocalDateTime now = LocalDateTime.now(clock);
		EstimateListFilter appliedFilter = Objects.requireNonNullElse(filter, EstimateListFilter.ALL);
		Slice<EstimateResponse> page = estimateResponseRepository.findShopPage(shopId,
			Objects.requireNonNullElse(cursor, Long.MAX_VALUE), now, appliedFilter.getStatuses(),
			PageRequest.ofSize(pageSize));

		List<Item> items = page.stream().map(response -> toItem(response, now)).toList();
		Long nextCursor = page.hasNext() ? items.getLast().estimateResponseId() : null;
		return new ShopEstimateListResponse(items, page.getSize(), page.hasNext(), nextCursor);
	}

	/** 사장님이 자기 샵에 들어온 견적 요청 하나를 본다. 견적서를 보냈으면 그 내용과 예약 가능 일정도 함께 준다. */
	public ShopEstimateDetailResponse getShopEstimate(Long userId, Long shopId, Long estimateResponseId) {
		requireOwner(userId, shopId);
		EstimateResponse response = estimateResponseRepository.findShopDetail(estimateResponseId, shopId)
			.orElseThrow(() -> new CustomException(EstimateErrorCode.NOT_FOUND));
		Estimate estimate = response.getEstimate();
		LocalDateTime now = LocalDateTime.now(clock);

		return new ShopEstimateDetailResponse(
			response.getId(),
			estimate.getId(),
			displayStatus(response.getStatus(), response.getExpiresAt(), now),
			maskName(estimate.getUser().getName()),
			imageUrlService.readUrl(estimate.getEstimateImageUrl()),
			estimate.getRequestType(),
			estimate.getExtensionRequired(),
			estimate.getRemovalType(),
			estimate.getCustomerRequest(),
			estimate.getPreferredSlots().stream().sorted(Comparator.comparing(PreferredSlot::date)).toList(),
			estimate.getCreatedAt(),
			response.getExpiresAt(),
			response.getDeclineReason(),
			toProposal(response)
		);
	}

	/** 가격은 견적서를 보낼 때만 채워지므로, 가격이 없으면 아직 보낸 견적서가 없다. */
	private Proposal toProposal(EstimateResponse response) {
		if (response.getPrice() == null) {
			return null;
		}
		List<Schedule> schedules = estimateScheduleRepository.findAllWithDesigner(response.getId()).stream()
			.map(schedule -> new Schedule(
				schedule.getStartsAt().toLocalDate(),
				schedule.getTimeType(),
				schedule.getStartsAt().toLocalTime(),
				schedule.getEndsAt().toLocalTime(),
				schedule.getDesigner().getId(),
				schedule.getDesigner().getName()))
			.toList();
		return new Proposal(response.getPrice(), response.getDurationTimes(), response.getShopNote(),
			response.getRespondedAt(), schedules);
	}

	private void requireOwner(Long userId, Long shopId) {
		Shop shop = shopRepository.findById(shopId)
			.orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
		if (!userId.equals(shop.getUser().getId())) {
			throw new CustomException(ShopErrorCode.NOT_OWNER);
		}
	}

	private Item toItem(EstimateResponse response, LocalDateTime now) {
		Estimate estimate = response.getEstimate();
		return new Item(
			response.getId(),
			estimate.getId(),
			displayStatus(response.getStatus(), response.getExpiresAt(), now),
			maskName(estimate.getUser().getName()),
			imageUrlService.readUrl(estimate.getEstimateImageUrl()),
			estimate.getPreferredSlots().stream().map(PreferredSlot::date).distinct().sorted().toList(),
			estimate.getCreatedAt()
		);
	}

	/**
	 * 쿼리와 같은 규칙: 응답 만료 시각이 지난 PENDING(답변 전 요청 만료)과
	 * PROPOSED(견적서를 받은 고객이 24시간 안에 고르지 않음)는 EXPIRED로 보여준다.
	 */
	static EstimateResponseStatus displayStatus(EstimateResponseStatus status, LocalDateTime expiresAt,
			LocalDateTime now) {
		boolean expirable = status == EstimateResponseStatus.PENDING || status == EstimateResponseStatus.PROPOSED;
		if (expirable && expiresAt != null && !expiresAt.isAfter(now)) {
			return EstimateResponseStatus.EXPIRED;
		}
		return status;
	}

	/** 성 한 글자만 남기고 가린다. 이름 길이도 드러나지 않게 항상 '**'를 붙인다. */
	static String maskName(String name) {
		if (name == null || name.isBlank()) {
			return MASK;
		}
		String stripped = name.strip();
		return stripped.substring(0, stripped.offsetByCodePoints(0, 1)) + MASK;
	}
}
