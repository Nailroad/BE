package nailroad.domain.estimate.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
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
import nailroad.domain.estimate.enums.SlotTimeType;
import nailroad.domain.estimate.repository.EstimateRepository;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.image.enums.ImagePurpose;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.enums.ShopStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.exception.CustomException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EstimateService {

	/** ImageUploadUrlService가 발급하는 키 형식: estimates/{userId}/{uuid}.{확장자} */
	private static final Pattern UPLOADED_KEY_FILE = Pattern.compile("[0-9a-f-]{36}\\.(jpg|png|webp|heic|heif)");

	private final EstimateRepository estimateRepository;
	private final EstimateResponseRepository estimateResponseRepository;
	private final DesignRepository designRepository;
	private final ShopRepository shopRepository;
	private final UserRepository userRepository;
	private final Clock clock;
	private final long expiresInHours;

	public EstimateService(EstimateRepository estimateRepository,
			EstimateResponseRepository estimateResponseRepository, DesignRepository designRepository,
			ShopRepository shopRepository, UserRepository userRepository, Clock clock,
			@Value("${app.estimate.expires-in-hours:24}") long expiresInHours) {
		this.estimateRepository = estimateRepository;
		this.estimateResponseRepository = estimateResponseRepository;
		this.designRepository = designRepository;
		this.shopRepository = shopRepository;
		this.userRepository = userRepository;
		this.clock = clock;
		this.expiresInHours = expiresInHours;
	}

	@Transactional
	public EstimateCreateResponse create(Long userId, EstimateCreateRequest request) {
		LocalDateTime now = LocalDateTime.now(clock);
		validateSlots(request.preferredSlots(), now.toLocalDate());
		Design design = findDesign(request);
		String imageKey = design != null ? design.getDesignImageUrl() : validateUploadedKey(userId, request.imageKey());

		if (request.requestType() == EstimateRequestType.REGION) {
			// 여러 샵 요청은 반경 내 샵 조회 API와 함께 구현한다.
			throw new CustomException(EstimateErrorCode.REGION_NOT_SUPPORTED);
		}
		Shop shop = findRequestableShop(userId, request.shopId());
		// 지정샵은 고객이 샵 영업시간을 보고 일정을 고르므로, 모든 일정이 영업시간 안에 있어야 한다.
		if (!ShopBusinessHourMatcher.withinAll(shop.getBusinessHour(), request.preferredSlots())) {
			throw new CustomException(EstimateErrorCode.OUTSIDE_BUSINESS_HOURS);
		}

		Estimate estimate = estimateRepository.save(Estimate.builder()
			.user(userRepository.getReferenceById(userId))
			.design(design)
			.estimateImageUrl(imageKey)
			.requestType(EstimateRequestType.SINGLE)
			.preferredSlots(request.preferredSlots())
			.expiresAt(now.plusHours(expiresInHours))
			.extensionRequired(request.extensionRequired())
			.removalType(request.removalType())
			.customerRequest(blankToNull(request.customerRequest()))
			.build());
		estimateResponseRepository.save(EstimateResponse.builder()
			.estimate(estimate).shop(shop).status(EstimateResponseStatus.PENDING).build());
		return new EstimateCreateResponse(estimate.getId(), estimate.getExpiresAt(), 1);
	}

	/** 당일·과거 날짜는 전화 예약만 가능하므로 거절하고, 날짜 중복과 1시간 단위를 확인한다. */
	private void validateSlots(List<PreferredSlot> slots, LocalDate today) {
		Set<LocalDate> dates = new HashSet<>();
		for (PreferredSlot slot : slots) {
			if (!slot.date().isAfter(today)) {
				throw new CustomException(EstimateErrorCode.SAME_DAY_NOT_ALLOWED);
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
		return designRepository.findById(request.designId())
			.orElseThrow(() -> new CustomException(DesignErrorCode.DESIGN_NOT_FOUND));
	}

	/** 업로드 이미지는 요청한 회원 경로(estimates/{userId}/)로 발급된 키만 허용한다. */
	private String validateUploadedKey(Long userId, String imageKey) {
		String prefix = ImagePurpose.ESTIMATE.getKeyPrefix() + "/" + userId + "/";
		if (!imageKey.startsWith(prefix)
				|| !UPLOADED_KEY_FILE.matcher(imageKey.substring(prefix.length())).matches()) {
			throw new CustomException(EstimateErrorCode.INVALID_IMAGE_KEY);
		}
		return imageKey;
	}

	/** 승인되고 영업 중인 샵만 견적을 받을 수 있고, 자기 샵에는 요청할 수 없다. */
	private Shop findRequestableShop(Long userId, Long shopId) {
		if (shopId == null) {
			throw new CustomException(EstimateErrorCode.TARGET_REQUIRED);
		}
		Shop shop = shopRepository.findById(shopId)
			.filter(found -> found.getApprovalStatus() == ShopApprovalStatus.APPROVED)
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
