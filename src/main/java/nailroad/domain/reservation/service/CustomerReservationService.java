package nailroad.domain.reservation.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.estimate.entity.EstimateResponse;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.code.ReservationErrorCode;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.CurrentResponse;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.Deposit;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.DetailResponse;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.DisplayStatus;
import nailroad.domain.reservation.dto.response.CustomerReservationQueryResponse.PastListResponse;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.reservation.repository.ReservationPaymentRepository;
import nailroad.domain.reservation.repository.ReservationRepository;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 고객이 매칭 > 예약 탭에서 진행 중인 예약, 지난 예약, 예약 상세를 조회한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CustomerReservationService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;

	private final ReservationRepository reservationRepository;
	private final ReservationPaymentRepository reservationPaymentRepository;
	private final CloudFrontImageUrlService imageUrlService;
	private final Clock clock;

	@Value("${app.reservation.deposit-account.bank-name:}")
	private String depositBankName;
	@Value("${app.reservation.deposit-account.account-number:}")
	private String depositAccountNumber;
	@Value("${app.reservation.deposit-account.account-holder:}")
	private String depositAccountHolder;

	/** 고객은 진행 중인 예약을 하나만 가질 수 있다. 없으면 null이다. */
	public CurrentResponse getCurrent(Long userId) {
		LocalDateTime now = LocalDateTime.now(clock);
		return reservationRepository.findCurrentByUserId(userId, ReservationStatus.IN_PROGRESS_STATUSES,
				ReservationStatus.SCHEDULED_STATUSES, now, PageRequest.ofSize(1)).stream()
			.findFirst()
			.map(reservation -> {
				EstimateResponse response = reservation.getEstimateSchedule().getEstimateResponse();
				return new CurrentResponse(reservation.getId(), displayStatus(reservation, now),
					response.getShop().getShopName(), imageUrl(response.getEstimate()), reservation.getStartsAt(),
					response.getDurationTimes(), deposit(reservation));
			})
			.orElse(null);
	}

	public PastListResponse getPast(Long userId, Long cursor, Integer size) {
		int pageSize = Objects.requireNonNullElse(size, DEFAULT_PAGE_SIZE);
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE || (cursor != null && cursor < 1)) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		LocalDateTime now = LocalDateTime.now(clock);
		Slice<Reservation> page = reservationRepository.findPastPageByUserId(userId,
			ReservationStatus.CLOSED_STATUSES, ReservationStatus.SCHEDULED_STATUSES, now,
			Objects.requireNonNullElse(cursor, Long.MAX_VALUE), PageRequest.ofSize(pageSize));

		List<PastListResponse.Item> items = page.stream().map(reservation -> toItem(reservation, now)).toList();
		Long nextCursor = page.hasNext() ? items.getLast().reservationId() : null;
		return new PastListResponse(items, pageSize, page.hasNext(), nextCursor);
	}

	public DetailResponse getDetail(Long userId, Long reservationId) {
		Reservation reservation = reservationRepository.findCustomerDetail(userId, reservationId)
			.orElseThrow(() -> new CustomException(ReservationErrorCode.RESERVATION_NOT_FOUND));
		EstimateResponse response = reservation.getEstimateSchedule().getEstimateResponse();
		Estimate estimate = response.getEstimate();
		return new DetailResponse(reservation.getId(), displayStatus(reservation, LocalDateTime.now(clock)),
			response.getShop().getShopName(), imageUrl(estimate), estimate.getExtensionRequired(),
			estimate.getRemovalType(), estimate.getCustomerRequest(), reservation.getStartsAt(),
			response.getDurationTimes(), deposit(reservation));
	}

	private PastListResponse.Item toItem(Reservation reservation, LocalDateTime now) {
		EstimateResponse response = reservation.getEstimateSchedule().getEstimateResponse();
		return new PastListResponse.Item(reservation.getId(), displayStatus(reservation, now),
			response.getShop().getShopName(), response.getShop().getShopAddress(),
			imageUrl(response.getEstimate()), reservation.getStartsAt(), response.getPrice());
	}

	/** 시술 종료 시각이 지난 확정 예약은 시술 완료로 보여준다. */
	private DisplayStatus displayStatus(Reservation reservation, LocalDateTime now) {
		if (ReservationStatus.SCHEDULED_STATUSES.contains(reservation.getStatus())
			&& !reservation.getEndsAt().isAfter(now)) {
			return DisplayStatus.COMPLETED;
		}
		return DisplayStatus.valueOf(reservation.getStatus().name());
	}

	/** 입금 대기일 때만 예약금과 입금할 운영 계좌를 보여준다. */
	private Deposit deposit(Reservation reservation) {
		if (reservation.getStatus() != ReservationStatus.DEPOSIT_PENDING) {
			return null;
		}
		return reservationPaymentRepository.findById(reservation.getId())
			.map(payment -> new Deposit(payment.getDepositPrice(), payment.getDepositDueAt(), depositBankName,
				depositAccountNumber, depositAccountHolder))
			.orElse(null);
	}

	private String imageUrl(Estimate estimate) {
		return imageUrlService.readUrl(estimate.getEstimateImageUrl());
	}
}
