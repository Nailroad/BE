package nailroad.domain.user.service;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignLike;
import nailroad.domain.design.repository.DesignLikeRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.entity.ShopLike;
import nailroad.domain.shop.repository.ShopLikeRepository;
import nailroad.domain.user.dto.MyLikeResponse.DesignItem;
import nailroad.domain.user.dto.MyLikeResponse.LikePage;
import nailroad.domain.user.dto.MyLikeResponse.ShopItem;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 마이 탭의 나의 찜에서 찜한 디자인과 네일샵을 조회한다. 승인되지 않은 샵은 빼고 보여준다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MyLikeService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;

	private final DesignLikeRepository designLikeRepository;
	private final ShopLikeRepository shopLikeRepository;
	private final CloudFrontImageUrlService imageUrlService;

	public LikePage<DesignItem> getDesignLikes(Long userId, Long cursor, Integer size) {
		int pageSize = pageSize(cursor, size);
		return page(designLikeRepository.findMyLikes(userId, maxExclusiveId(cursor), PageRequest.ofSize(pageSize)),
			DesignLike::getId, like -> toItem(like.getDesign()), pageSize, designLikeRepository.countMyLikes(userId));
	}

	public LikePage<ShopItem> getShopLikes(Long userId, Long cursor, Integer size) {
		int pageSize = pageSize(cursor, size);
		return page(shopLikeRepository.findMyLikes(userId, maxExclusiveId(cursor), PageRequest.ofSize(pageSize)),
			ShopLike::getId, like -> toItem(like.getShop()), pageSize, shopLikeRepository.countMyLikes(userId));
	}

	/** 다음 페이지 커서는 이 페이지 마지막 찜의 ID다. */
	private static <T, R> LikePage<R> page(Slice<T> likes, Function<T, Long> likeId, Function<T, R> toItem,
		int pageSize, long totalCount) {
		Long nextCursor = likes.hasNext() ? likeId.apply(likes.getContent().getLast()) : null;
		return new LikePage<>(likes.map(toItem).getContent(), pageSize, likes.hasNext(), nextCursor, totalCount);
	}

	private DesignItem toItem(Design design) {
		return new DesignItem(design.getId(), imageUrlService.readUrl(design.getDesignImageUrl()),
			design.getImageWidth(), design.getImageHeight());
	}

	private ShopItem toItem(Shop shop) {
		List<String> images = shop.getShopImage();
		return new ShopItem(shop.getId(), shop.getShopName(),
			images.isEmpty() ? null : imageUrlService.readUrl(images.getFirst()), shop.getShopAddress());
	}

	private static int pageSize(Long cursor, Integer size) {
		int pageSize = Objects.requireNonNullElse(size, DEFAULT_PAGE_SIZE);
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE || (cursor != null && cursor < 1)) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		return pageSize;
	}

	private static long maxExclusiveId(Long cursor) {
		return Objects.requireNonNullElse(cursor, Long.MAX_VALUE);
	}
}
