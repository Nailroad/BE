package nailroad.domain.reservation.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.DetailResponse;
import nailroad.domain.reservation.dto.response.OwnerReservationQueryResponse.ListResponse;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.entity.ReservationPayment;
import nailroad.domain.reservation.enums.OwnerReservationFilter;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationPaymentRepository;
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

	private final ReservationRepository reservationRepository;
	private final ReservationPaymentRepository reservationPaymentRepository;
	private final CloudFrontImageUrlService imageUrlService;

	public ListResponse getList(Long ownerId, OwnerReservationFilter filter, Long cursor, Integer size) {
		int pageSize = Objects.requireNonNullElse(size, DEFAULT_PAGE_SIZE);
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE || (cursor != null && cursor < 1)) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		Set<ReservationStatus> statuses = Objects.requireNonNullElse(filter, OwnerReservationFilter.ALL).statuses();
		long maxExclusiveId = Objects.requireNonNullElse(cursor, Long.MAX_VALUE);
		Slice<Reservation> page = reservationRepository.findOwnerPage(ownerId, statuses, maxExclusiveId,
			PageRequest.ofSize(pageSize));

		List<ListResponse.Item> items = page.stream().map(this::toItem).toList();
		Long nextCursor = page.hasNext() ? items.getLast().reservationId() : null;
		return new ListResponse(items, pageSize, page.hasNext(), nextCursor,
			reservationRepository.countOwnerReservations(ownerId, statuses));
	}

	public DetailResponse getDetail(Long ownerId, Long reservationId) {
		Reservation reservation = reservationRepository.findOwnerDetail(ownerId, reservationId)
			.orElseThrow(() -> new CustomException(ReservationErrorCode.RESERVATION_NOT_FOUND));
		EstimateSchedule schedule = reservation.getEstimateSchedule();
		EstimateResponse response = schedule.getEstimateResponse();
		Estimate estimate = response.getEstimate();
		return new DetailResponse(reservation.getId(), reservation.getStatus(), reservation.getUser().getName(),
			reservation.getStatus() == ReservationStatus.CONFIRMED ? reservation.getUser().getPhone() : null,
			imageUrlService.readUrl(estimate.getEstimateImageUrl()), estimate.getExtensionRequired(),
			estimate.getExtensionCount(), estimate.getRemovalType(), estimate.getRemovalItems(), reservation.getStartsAt(), schedule.getDesigner().getName(),
			response.getPrice(), response.getDurationTimes(), estimate.getCustomerRequest(), depositDueAt(reservation),
			reservation.getCancelledBy(), reservation.getCancelReason());
	}

	/** 입금 대기일 때만 입금 기한을 보여준다. */
	private LocalDateTime depositDueAt(Reservation reservation) {
		if (reservation.getStatus() != ReservationStatus.DEPOSIT_PENDING) {
			return null;
		}
		return reservationPaymentRepository.findById(reservation.getId())
			.map(ReservationPayment::getDepositDueAt)
			.orElse(null);
	}

	private ListResponse.Item toItem(Reservation reservation) {
		Estimate estimate = reservation.getEstimateSchedule().getEstimateResponse().getEstimate();
		return new ListResponse.Item(reservation.getId(), reservation.getStatus(), reservation.getUser().getName(),
			imageUrlService.readUrl(estimate.getEstimateImageUrl()), reservation.getStartsAt(),
			reservation.getUpdatedAt());
	}
}
