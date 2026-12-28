package nailroad.domain.shop.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.notification.event.OpsMessageEvent;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.dto.request.ShopRegistrationRequest;
import nailroad.domain.shop.dto.request.ShopUpdateRequest;
import nailroad.domain.shop.dto.response.ShopQueryResponse.DetailResponse;
import nailroad.domain.shop.dto.response.ShopRegistrationResponse;
import nailroad.domain.shop.dto.response.ShopUpdateResponse;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.ShopPrice;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.enums.ShopStatus;
import nailroad.domain.shop.integration.AddressClient;
import nailroad.domain.shop.integration.AddressClient.Coordinates;
import nailroad.domain.shop.repository.ShopPriceRepository;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class ShopService {

	private static final Set<ShopApprovalStatus> DUPLICATE_REGISTRATION_STATUSES =
		Set.of(ShopApprovalStatus.PENDING, ShopApprovalStatus.APPROVED);

	private final EntityManager entityManager;
	private final ShopRepository shopRepository;
	private final ShopPriceRepository shopPriceRepository;
	private final AddressClient coordinateClient;
	private final TransactionTemplate transactionTemplate;
	private final ApplicationEventPublisher eventPublisher;

	public ShopRegistrationResponse register(Long userId, ShopRegistrationRequest request) {
		requireUserId(userId);
		checkDuplicate(userId, request);
		Optional<Coordinates> coordinates = coordinateClient.lookup(request.shopAddress());
		return transactionTemplate.execute(status -> saveRegistration(userId, request, coordinates));
	}

	@Transactional
	public ShopUpdateResponse update(Long userId, Long shopId, ShopUpdateRequest request) {
		requireUserId(userId);
		// 가격 목록을 지우고 다시 저장하는 동안 같은 샵의 다른 수정 요청이 끼어들지 않도록 샵 행을 잠근다.
		Shop shop = entityManager.find(Shop.class, shopId, LockModeType.PESSIMISTIC_WRITE);
		if (shop == null || shop.getDeletedAt() != null) {
			throw new CustomException(ShopErrorCode.NOT_FOUND);
		}
		if (!userId.equals(shop.getUser().getId())) {
			throw new CustomException(ShopErrorCode.NOT_OWNER);
		}
		if (shop.getApprovalStatus() != ShopApprovalStatus.APPROVED) {
			throw new CustomException(ShopErrorCode.NOT_APPROVED);
		}

		if (request.imageKeys() != null) {
			String shopImagePrefix = "shops/" + shopId + "/";
			if (request.imageKeys().stream().anyMatch(key -> !key.startsWith(shopImagePrefix))) {
				throw new CustomException(ShopErrorCode.INVALID_IMAGE_KEY);
			}
		}

		shop.updateBasicInfo(request.shopPhone(), request.businessHours(), request.status(),
			request.facilities(), request.imageKeys(), request.introduction(), request.events());
		if (request.prices() != null) {
			replacePrices(shop, request.prices());
		}
		List<DetailResponse.Price> prices = shopPriceRepository.findAllByShop_IdOrderByIdAsc(shopId).stream()
			.map(DetailResponse.Price::from)
			.toList();
		return new ShopUpdateResponse(shop.getId(), shop.getShopPhone(), shop.getBusinessHour(),
			shop.getStatus(), shop.getFacility(), shop.getShopImage(), shop.getIntroduction(), shop.getEvents(), prices);
	}

	// 가격 정보는 요청 순서대로 다시 저장해 ID 오름차순이 곧 노출 순서가 되도록 한다.
	private void replacePrices(Shop shop, List<ShopUpdateRequest.Price> prices) {
		shopPriceRepository.deleteAllByShopId(shop.getId());
		shopPriceRepository.saveAll(prices.stream()
			.map(price -> ShopPrice.builder()
				.shop(shop)
				.serviceName(price.serviceName())
				.servicePrice(price.servicePrice())
				.build())
			.toList());
	}

	private void requireUserId(Long userId) {
		if (userId == null || userId < 1) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
	}

	private ShopRegistrationResponse saveRegistration(
		Long userId, ShopRegistrationRequest request, Optional<Coordinates> coordinates
	) {
		// 좌표 조회 중에 탈퇴했을 수 있어, 회원을 잠그고 탈퇴 여부를 다시 확인한 뒤 저장한다.
		User user = entityManager.find(User.class, userId, LockModeType.PESSIMISTIC_WRITE);
		if (user == null || user.getDeletedAt() != null) {
			throw new AuthException(AuthErrorCode.USER_NOT_FOUND);
		}

		Shop shop = shopRepository.save(Shop.builder()
			.user(user)
			.shopName(request.shopName())
			.shopOwnerPhone(request.shopOwnerPhone())
			.shopPhone(request.shopPhone())
			.bankName(request.bankName())
			.accountNumber(request.accountNumber())
			.accountHolder(request.accountHolder())
			.shopAddress(request.shopAddress())
			.detailAddress(request.detailAddress())
			.latitude(coordinates.map(Coordinates::latitude).orElse(null))
			.longitude(coordinates.map(Coordinates::longitude).orElse(null))
			.approvalStatus(ShopApprovalStatus.PENDING)
			.status(ShopStatus.PAUSED)
			.build());
		eventPublisher.publishEvent(new OpsMessageEvent("**새 입점 신청이 왔어요**\n샵: " + shop.getShopName()));
		return new ShopRegistrationResponse(shop.getId(), shop.getApprovalStatus());
	}

	private void checkDuplicate(Long userId, ShopRegistrationRequest request) {
		if (shopRepository.existsByUser_IdAndShopNameAndShopAddressAndApprovalStatusInAndDeletedAtIsNull(
			userId, request.shopName(), request.shopAddress(), DUPLICATE_REGISTRATION_STATUSES)) {
			throw new CustomException(ShopErrorCode.DUPLICATE_REGISTRATION);
		}
	}
}
