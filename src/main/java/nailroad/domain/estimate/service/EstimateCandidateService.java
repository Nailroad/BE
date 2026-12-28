package nailroad.domain.estimate.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import nailroad.domain.estimate.dto.EstimateCandidateShopResponse;
import nailroad.domain.estimate.dto.EstimateCandidateShopResponse.Item;
import nailroad.domain.estimate.repository.EstimateResponseRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.ShopRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 여러 샵 견적에서 고객이 보낼 샵을 고를 수 있도록 반경 안 후보 샵 목록을 보여준다. */
@Service
public class EstimateCandidateService {

	/** 후보 조회 쿼리와 같은 지구 반지름(km) */
	private static final double EARTH_RADIUS_KM = 6371;

	private final ShopRepository shopRepository;
	private final EstimateResponseRepository estimateResponseRepository;
	private final CloudFrontImageUrlService imageUrlService;
	private final Clock clock;

	public EstimateCandidateService(ShopRepository shopRepository,
			EstimateResponseRepository estimateResponseRepository, CloudFrontImageUrlService imageUrlService,
			Clock clock) {
		this.shopRepository = shopRepository;
		this.estimateResponseRepository = estimateResponseRepository;
		this.imageUrlService = imageUrlService;
		this.clock = clock;
	}

	/**
	 * 반경 안에서 견적 요청을 받을 수 있는 샵(본인 샵 제외)을 가까운 순으로 돌려준다.
	 * 이 고객의 활성 요청이 이미 2건인 샵도 목록에는 보이되 requestable=false로 표시한다.
	 * 영업시간은 함께 내려주고, 고른 일정과 맞는지는 요청을 등록할 때 서버가 다시 확인한다.
	 */
	@Transactional(readOnly = true)
	public EstimateCandidateShopResponse findCandidates(Long userId, BigDecimal latitude, BigDecimal longitude,
			Double radiusKm) {
		EstimateSearchArea.validate(latitude, longitude, radiusKm);
		List<Shop> shops = shopRepository.findEstimateCandidatesInRadius(userId, latitude, longitude, radiusKm);
		if (shops.isEmpty()) {
			return new EstimateCandidateShopResponse(List.of());
		}

		Set<Long> full = estimateResponseRepository.findShopIdsAtActiveLimit(userId,
			shops.stream().map(Shop::getId).toList(), LocalDateTime.now(clock),
			EstimateService.ACTIVE_REQUESTS_PER_SHOP_LIMIT);
		List<Item> items = shops.stream()
			.map(shop -> new Item(shop.getId(), shop.getShopName(), shop.getShopAddress(),
				shop.getLatitude(), shop.getLongitude(), distanceKm(latitude, longitude, shop),
				shop.getShopImage().stream().map(imageUrlService::readUrl).toList(),
				shop.getBusinessHour(), !full.contains(shop.getId())))
			.sorted(Comparator.comparingDouble(Item::distanceKm).thenComparing(Item::shopId))
			.toList();
		return new EstimateCandidateShopResponse(items);
	}

	/** 후보 조회 쿼리와 같은 구면 코사인 법칙으로 거리를 구한다. */
	private static double distanceKm(BigDecimal latitude, BigDecimal longitude, Shop shop) {
		double lat1 = Math.toRadians(latitude.doubleValue());
		double lat2 = Math.toRadians(shop.getLatitude().doubleValue());
		double dLng = Math.toRadians(shop.getLongitude().doubleValue() - longitude.doubleValue());
		double cos = Math.sin(lat1) * Math.sin(lat2) + Math.cos(lat1) * Math.cos(lat2) * Math.cos(dLng);
		double km = EARTH_RADIUS_KM * Math.acos(Math.min(1.0, cos));
		return BigDecimal.valueOf(km).setScale(2, RoundingMode.HALF_UP).doubleValue();
	}
}
