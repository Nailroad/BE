package nailroad.domain.estimate.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.estimate.code.EstimateErrorCode;
import nailroad.domain.estimate.dto.EstimateCreateRequest;
import nailroad.domain.estimate.dto.EstimateCreateResponse;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.PreferredSlot;
import nailroad.domain.estimate.enums.EstimateRequestType;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.estimate.enums.RemovalItem;
import nailroad.domain.estimate.enums.RemovalType;
import nailroad.domain.estimate.enums.SlotTimeType;
import nailroad.domain.estimate.repository.EstimateRepository;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.image.enums.ImagePurpose;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.service.NotificationService;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EstimateService {

	private static final int MAX_PREFERRED_DAYS_AHEAD = 14;
	private static final long EXPIRATION_HOURS = 24;
	/** 고객당 하루(한국 시간 00:00 기준) 신규 요청 수 */
	private static final int DAILY_REQUEST_LIMIT = 5;
	/** 같은 고객이 같은 샵에 동시에 가질 수 있는 활성 요청 수 */
	static final int ACTIVE_REQUESTS_PER_SHOP_LIMIT = 2;

	private final EstimateRepository estimateRepository;
	private final EstimateResponseRepository estimateResponseRepository;
	private final DesignRepository designRepository;
	private final ShopRepository shopRepository;
	private final UserRepository userRepository;
	private final NotificationService notificationService;
	private final Clock clock;

	public EstimateService(EstimateRepository estimateRepository,
			EstimateResponseRepository estimateResponseRepository, DesignRepository designRepository,
			ShopRepository shopRepository, UserRepository userRepository,
			NotificationService notificationService, Clock clock) {
		this.estimateRepository = estimateRepository;
		this.estimateResponseRepository = estimateResponseRepository;
		this.designRepository = designRepository;
		this.shopRepository = shopRepository;
		this.userRepository = userRepository;
		this.notificationService = notificationService;
		this.clock = clock;
	}

	@Transactional
	public EstimateCreateResponse create(Long userId, EstimateCreateRequest request) {
		// 같은 고객의 동시 요청이 횟수 제한을 함께 통과하지 않도록 회원 행을 잠그고 센다.
		User user = userRepository.findByIdForUpdate(userId)
			.orElseThrow(() -> new CustomException(GlobalErrorCode.UNAUTHORIZED));
		// 잠금을 기다리는 사이 날짜가 바뀔 수 있으므로, 현재 시각은 잠금을 얻은 뒤에 읽는다.
		LocalDateTime now = LocalDateTime.now(clock);
		validateSlots(request.preferredSlots(), now.toLocalDate());
		Design design = findDesign(request);
		validateDesignShop(design, request);
		String imageKey = design != null ? design.getDesignImageUrl() : validateUploadedKey(userId, request.imageKey());

		checkDailyLimit(userId, now);

		// 발송 대상이 없으면 여기서 예외가 나고 아무것도 저장되지 않으므로, 하루 요청 횟수에도 들어가지 않는다.
		List<Shop> targets = request.requestType() == EstimateRequestType.SINGLE
			? List.of(findSingleTarget(userId, request, now))
			: findRegionTargets(userId, request, now);

		Estimate estimate = estimateRepository.save(toEstimate(user, design, imageKey, request, now));
		List<EstimateResponse> responses = targets.stream()
			.map(shop -> EstimateResponse.builder()
				.estimate(estimate).shop(shop).status(EstimateResponseStatus.PENDING)
				.expiresAt(estimate.getExpiresAt()).build())
			.toList();
		estimateResponseRepository.saveAll(responses);
		notifyOwners(user, responses);
		return new EstimateCreateResponse(estimate.getId(), estimate.getExpiresAt(), targets.size());
	}

	/**
	 * 요청받은 샵의 사장님들에게 고객 이름을 담아 알린다.
	 * 알림을 저장할 때 받는 회원 행을 잠그므로, 같은 샵들에 동시에 요청해도 교착 상태가 되지 않도록 사장님 ID 순서로 보낸다.
	 */
	private void notifyOwners(User customer, List<EstimateResponse> responses) {
		responses.stream()
			.sorted(Comparator.comparing(response -> response.getShop().getUser().getId()))
			.forEach(response -> notificationService.notify(response.getShop().getUser().getId(),
				NotificationType.ESTIMATE_REQUESTED, "새 견적 요청이 왔어요", customer.getCustomerDisplayName(),
				response.getId()));
	}

	/** 지정샵: 샵당 활성 요청 한도를 넘으면 거절하고, 모든 일정이 영업시간 안에 있어야 한다. */
	private Shop findSingleTarget(Long userId, EstimateCreateRequest request, LocalDateTime now) {
		Shop shop = findRequestableShop(userId, request.shopId());
		if (estimateResponseRepository.countActiveByUserAndShop(userId, shop.getId(), now)
				>= ACTIVE_REQUESTS_PER_SHOP_LIMIT) {
			throw new CustomException(EstimateErrorCode.SHOP_ACTIVE_LIMIT_EXCEEDED);
		}
		// 지정샵은 고객이 샵 영업시간을 보고 일정을 고르므로, 모든 일정이 영업시간 안에 있어야 한다.
		if (!ShopBusinessHourMatcher.withinAll(shop.getBusinessHour(), request.preferredSlots())) {
			throw new CustomException(EstimateErrorCode.OUTSIDE_BUSINESS_HOURS);
		}
		return shop;
	}

	/**
	 * 여러 샵: 고객이 후보 목록에서 고른 샵(shopIds)에 보낸다.
	 * 목록을 본 뒤 상황이 바뀔 수 있으므로, 고른 샵마다 다음을 다시 확인하고 하나라도 어긋나면 요청 전체를 거절한다.
	 * 고객이 직접 고른 샵을 서버가 몰래 빼면 보냈다고 생각한 샵에 요청이 가지 않기 때문이다.
	 * <ul>
	 *   <li>반경 안의 영업 중인 공개 샵이고 본인 샵이 아닐 것 (아니면 SELECTED_SHOP_NOT_AVAILABLE)</li>
	 *   <li>희망 일정 하나라도 영업시간과 겹칠 것 (아니면 SELECTED_SHOP_CLOSED)</li>
	 *   <li>이 고객의 활성 요청이 2건 미만일 것 (아니면 SHOP_ACTIVE_LIMIT_EXCEEDED)</li>
	 * </ul>
	 */
	private List<Shop> findRegionTargets(Long userId, EstimateCreateRequest request, LocalDateTime now) {
		EstimateSearchArea.validate(request.latitude(), request.longitude(), request.radiusKm());
		if (request.shopIds() == null || request.shopIds().isEmpty()) {
			throw new CustomException(EstimateErrorCode.TARGET_REQUIRED);
		}
		List<Long> selectedIds = request.shopIds().stream().distinct().toList();

		Map<Long, Shop> candidates = shopRepository.findEstimateCandidatesInRadius(userId,
				request.latitude(), request.longitude(), request.radiusKm())
			.stream()
			.collect(Collectors.toMap(Shop::getId, Function.identity()));
		List<Shop> targets = new ArrayList<>();
		for (Long shopId : selectedIds) {
			Shop shop = candidates.get(shopId);
			if (shop == null) {
				throw new CustomException(EstimateErrorCode.SELECTED_SHOP_NOT_AVAILABLE);
			}
			if (!ShopBusinessHourMatcher.overlapsAny(shop.getBusinessHour(), request.preferredSlots())) {
				throw new CustomException(EstimateErrorCode.SELECTED_SHOP_CLOSED);
			}
			targets.add(shop);
		}

		if (!estimateResponseRepository.findShopIdsAtActiveLimit(userId, selectedIds, now,
				ACTIVE_REQUESTS_PER_SHOP_LIMIT).isEmpty()) {
			throw new CustomException(EstimateErrorCode.SHOP_ACTIVE_LIMIT_EXCEEDED);
		}
		return targets;
	}

	/** 여러 샵 요청일 때만 선택 위치와 반경을 저장한다. */
	private Estimate toEstimate(User user, Design design, String imageKey,
			EstimateCreateRequest request, LocalDateTime now) {
		boolean region = request.requestType() == EstimateRequestType.REGION;
		return Estimate.builder()
			.user(user)
			.design(design)
			.estimateImageUrl(imageKey)
			.requestType(request.requestType())
			.preferredSlots(request.preferredSlots())
			.expiresAt(expiresAt(now, request.preferredSlots()))
			.extensionRequired(request.extensionRequired())
			.extensionCount(request.extensionRequired() ? request.extensionCount() : null)
			.removalType(request.removalType())
			.removalItems(removalItems(request))
			.customerRequest(blankToNull(request.customerRequest()))
			.latitude(region ? request.latitude() : null)
			.longitude(region ? request.longitude() : null)
			.selectedLocation(region ? blankToNull(request.selectedLocation()) : null)
			.radiusKm(region ? request.radiusKm() : null)
			.build();
	}

	/** 제거가 필요할 때만 저장하고, 중복 선택은 한 번만 남긴다. */
	private static List<RemovalItem> removalItems(EstimateCreateRequest request) {
		if (request.removalType() == RemovalType.NONE) {
			return List.of();
		}
		return request.removalItems().stream().distinct().sorted().toList();
	}

	/**
	 * 하루 요청 횟수는 한국 시간 00:00에 초기화된다. 취소·거절·만료된 요청도 포함한다.
	 * created_at은 JPA 감사가 서버 시간대로 저장하므로, 한국 시간 자정을 서버 시간대로 바꿔 비교한다.
	 */
	private void checkDailyLimit(Long userId, LocalDateTime now) {
		LocalDateTime startOfToday = now.toLocalDate().atStartOfDay(clock.getZone())
			.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
		if (estimateRepository.countByUser_IdAndCreatedAtGreaterThanEqual(userId, startOfToday) >= DAILY_REQUEST_LIMIT) {
			throw new CustomException(EstimateErrorCode.DAILY_LIMIT_EXCEEDED);
		}
	}

	/**
	 * 요청 유효기간은 요청 시점부터 24시간이다.
	 * 단, 시술일 당일 00:00이 되면 미응답 요청은 만료되므로, 고를 수 있는 날짜가 남지 않는 시점(마지막 희망 날짜 00:00)을 넘지 않는다.
	 */
	private LocalDateTime expiresAt(LocalDateTime now, List<PreferredSlot> slots) {
		LocalDateTime lastSelectableMoment = slots.stream().map(PreferredSlot::date).max(LocalDate::compareTo)
			.orElseThrow().atStartOfDay();
		LocalDateTime twentyFourHours = now.plusHours(EXPIRATION_HOURS);
		return twentyFourHours.isBefore(lastSelectableMoment) ? twentyFourHours : lastSelectableMoment;
	}

	/** 희망 일정은 내일부터 14일 후까지 허용하고, 날짜 중복과 1시간 단위를 확인한다. */
	private void validateSlots(List<PreferredSlot> slots, LocalDate today) {
		Set<LocalDate> dates = new HashSet<>();
		for (PreferredSlot slot : slots) {
			if (!slot.date().isAfter(today)) {
				throw new CustomException(EstimateErrorCode.SAME_DAY_NOT_ALLOWED);
			}
			if (slot.date().isAfter(today.plusDays(MAX_PREFERRED_DAYS_AHEAD))) {
				throw new CustomException(EstimateErrorCode.SLOT_DATE_TOO_FAR);
			}
			if (!dates.add(slot.date())) {
				throw new CustomException(EstimateErrorCode.DUPLICATE_SLOT_DATE);
			}
			if (slot.timeType() == SlotTimeType.RANGE
					&& (!isOnTheHour(slot.startTime()) || !isOnTheHour(slot.endTime()))) {
				throw new CustomException(EstimateErrorCode.INVALID_SLOT_TIME);
			}
		}
	}

	private boolean isOnTheHour(LocalTime time) {
		return time.getMinute() == 0 && time.getSecond() == 0 && time.getNano() == 0;
	}

	/** designId와 imageKey 중 정확히 하나만 와야 한다. 디자인에서 요청하면 이미지는 서버가 디자인에서 가져온다. */
	private Design findDesign(EstimateCreateRequest request) {
		boolean hasDesign = request.designId() != null;
		boolean hasUpload = request.imageKey() != null && !request.imageKey().isBlank();
		if (hasDesign == hasUpload) {
			throw new CustomException(EstimateErrorCode.IMAGE_SOURCE_INVALID);
		}
		if (!hasDesign) {
			return null;
		}
		return designRepository.findByIdAndVisibleTrueAndDeletedAtIsNull(request.designId())
			.orElseThrow(() -> new CustomException(DesignErrorCode.DESIGN_NOT_FOUND));
	}

	/**
	 * 디자인은 샵에 속하므로, 디자인 상세에서는 그 샵에만 지정샵으로 요청할 수 있다.
	 * 직접 업로드(매칭) 요청은 지정샵과 여러 샵 모두 가능하다.
	 */
	private void validateDesignShop(Design design, EstimateCreateRequest request) {
		if (design == null) {
			return;
		}
		if (request.requestType() != EstimateRequestType.SINGLE
				|| (request.shopId() != null && !request.shopId().equals(design.getShop().getId()))) {
			throw new CustomException(EstimateErrorCode.DESIGN_SHOP_ONLY);
		}
	}

	/** 업로드 이미지는 요청한 회원 경로(estimates/{userId}/)로 발급된 키만 허용한다. */
	private String validateUploadedKey(Long userId, String imageKey) {
		String prefix = ImagePurpose.ESTIMATE.getKeyPrefix() + "/" + userId + "/";
		if (!imageKey.matches(prefix + ImagePurpose.FILE_NAME_PATTERN)) {
			throw new CustomException(EstimateErrorCode.INVALID_IMAGE_KEY);
		}
		return imageKey;
	}

	/** 공개 조회에 표시되고 영업 중인 샵만 견적을 받을 수 있고, 자기 샵에는 요청할 수 없다. */
	private Shop findRequestableShop(Long userId, Long shopId) {
		if (shopId == null) {
			throw new CustomException(EstimateErrorCode.TARGET_REQUIRED);
		}
		Shop shop = shopRepository.findPublicShop(shopId)
			.filter(found -> found.getStatus() == ShopStatus.OPERATING)
			.orElseThrow(() -> new CustomException(EstimateErrorCode.SHOP_NOT_AVAILABLE));
		if (userId.equals(shop.getUser().getId())) {
			throw new CustomException(EstimateErrorCode.OWN_SHOP);
		}
		return shop;
	}

	private String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}
}
