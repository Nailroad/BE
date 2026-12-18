package nailroad.domain.shop.service;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import nailroad.domain.image.enums.ImagePurpose;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.domain.shop.code.ReviewErrorCode;
import nailroad.domain.shop.dto.request.ReviewCreateRequest;
import nailroad.domain.shop.dto.response.ReviewCreateResponse;
import nailroad.domain.shop.entity.ShopReview;
import nailroad.domain.shop.repository.ShopReviewRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ShopReviewService {

	/** 업로드 URL 발급 시 만드는 파일 이름: {UUID}.{확장자} */
	private static final Pattern UPLOADED_KEY_FILE = Pattern.compile("[0-9a-f-]{36}\\.(jpg|png|webp|heic|heif)");

	private final ReservationRepository reservationRepository;
	private final ShopReviewRepository shopReviewRepository;

	/**
	 * 시술이 끝난 내 예약에 리뷰를 쓴다. 예약 하나에 리뷰는 하나다.
	 * 예약을 잠그고 확인해, 등록 버튼을 두 번 눌러도 리뷰가 하나만 생긴다.
	 */
	@Transactional
	public ReviewCreateResponse create(Long userId, Long reservationId, ReviewCreateRequest request) {
		List<String> imageKeys = validateImageKeys(userId, Objects.requireNonNullElse(request.imageKeys(), List.of()));
		Reservation reservation = reservationRepository.findByIdForUpdate(reservationId)
			.filter(found -> found.getUser().getId().equals(userId))
			.orElseThrow(() -> new CustomException(ReviewErrorCode.RESERVATION_NOT_FOUND));
		if (reservation.getStatus() != ReservationStatus.COMPLETED) {
			throw new CustomException(ReviewErrorCode.NOT_COMPLETED);
		}
		if (shopReviewRepository.existsByReservation_Id(reservationId)) {
			throw new CustomException(ReviewErrorCode.ALREADY_WRITTEN);
		}

		ShopReview review = shopReviewRepository.save(ShopReview.builder()
			.shop(reservation.getEstimateSchedule().getEstimateResponse().getShop())
			.user(reservation.getUser())
			.reservation(reservation)
			.rating(request.rating().floatValue())
			.content(request.content().strip())
			.reviewImages(imageKeys)
			.build());
		return new ReviewCreateResponse(review.getId());
	}

	/** 리뷰 사진은 작성자 경로(reviews/{userId}/)로 발급된 키만, 한 번씩만 쓸 수 있다. */
	private static List<String> validateImageKeys(Long userId, List<String> imageKeys) {
		String prefix = ImagePurpose.REVIEW.getKeyPrefix() + "/" + userId + "/";
		for (String imageKey : imageKeys) {
			if (!imageKey.startsWith(prefix)
					|| !UPLOADED_KEY_FILE.matcher(imageKey.substring(prefix.length())).matches()) {
				throw new CustomException(ReviewErrorCode.INVALID_IMAGE_KEY);
			}
		}
		if (new HashSet<>(imageKeys).size() != imageKeys.size()) {
			throw new CustomException(ReviewErrorCode.DUPLICATE_IMAGE_KEY);
		}
		return imageKeys;
	}
}
