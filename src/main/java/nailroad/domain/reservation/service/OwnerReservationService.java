package nailroad.domain.reservation.service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.DetailResponse;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.ListResponse;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 사장님이 매칭 > 예약 탭에서 내 샵의 예약을 조회한다. 예약의 견적 응답을 받은 샵의 주인인지로 거른다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OwnerReservationService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;
	/** 첫 페이지는 모든 예약보다 뒤에 있는 커서에서 시작한다. DB가 담을 수 있는 시각이어야 한다. */
	private static final Cursor FIRST_PAGE = new Cursor(LocalDateTime.of(9999, 12, 31, 23, 59, 59), Long.MAX_VALUE);

	private final ReservationRepository reservationRepository;
	private final CloudFrontImageUrlService imageUrlService;

	public ListResponse getList(Long ownerId, String cursor, Integer size) {
		int pageSize = Objects.requireNonNullElse(size, DEFAULT_PAGE_SIZE);
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		Cursor after = cursor == null ? FIRST_PAGE : Cursor.decode(cursor);
		Slice<Reservation> page = reservationRepository.findOwnerPage(ownerId, after.updatedAt(), after.id(),
			PageRequest.ofSize(pageSize));

		List<ListResponse.Item> items = page.stream().map(this::toItem).toList();
		String nextCursor = page.hasNext() ? Cursor.encode(page.getContent().getLast()) : null;
		return new ListResponse(items, pageSize, page.hasNext(), nextCursor);
	}

	public DetailResponse getDetail(Long ownerId, Long reservationId) {
		Reservation reservation = reservationRepository.findOwnerDetail(ownerId, reservationId)
			.orElseThrow(() -> new CustomException(ReservationErrorCode.RESERVATION_NOT_FOUND));
		EstimateSchedule schedule = reservation.getEstimateSchedule();
		EstimateResponse response = schedule.getEstimateResponse();
		Estimate estimate = response.getEstimate();
		return new DetailResponse(reservation.getId(), reservation.getStatus(), reservation.getUser().getName(),
			imageUrlService.readUrl(estimate.getEstimateImageUrl()), estimate.getExtensionRequired(),
			estimate.getRemovalType(), reservation.getStartsAt(), schedule.getDesigner().getName(),
			response.getPrice(), response.getDurationTimes(), estimate.getCustomerRequest());
	}

	private ListResponse.Item toItem(Reservation reservation) {
		Estimate estimate = reservation.getEstimateSchedule().getEstimateResponse().getEstimate();
		return new ListResponse.Item(reservation.getId(), reservation.getStatus(), reservation.getUser().getName(),
			imageUrlService.readUrl(estimate.getEstimateImageUrl()), reservation.getStartsAt(),
			reservation.getUpdatedAt());
	}

	/** 목록에서 마지막으로 받은 예약의 위치. 프론트는 값을 해석하지 않고 다음 요청에 그대로 돌려준다. */
	private record Cursor(LocalDateTime updatedAt, long id) {

		private static final String SEPARATOR = "|";

		static String encode(Reservation last) {
			String raw = last.getUpdatedAt() + SEPARATOR + last.getId();
			return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
		}

		/** "시각|ID" 형식이 아니거나 읽을 수 없는 값이면 잘못된 요청으로 거절한다. */
		static Cursor decode(String value) {
			try {
				String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
				int separator = raw.indexOf(SEPARATOR);
				if (separator <= 0 || separator == raw.length() - 1) {
					throw new CustomException(GlobalErrorCode.BAD_REQUEST);
				}
				return new Cursor(LocalDateTime.parse(raw.substring(0, separator)),
					Long.parseLong(raw.substring(separator + 1)));
			} catch (IllegalArgumentException | DateTimeParseException exception) {
				throw new CustomException(GlobalErrorCode.BAD_REQUEST);
			}
		}
	}
}
