package nailroad.domain.reservation.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 기한이 지난 예약 취소와 시술 완료 처리를 주기적으로 실행한다. 서버 한 대를 기준으로 한다. */
@Component
@RequiredArgsConstructor
public class ReservationAutoProcessScheduler {

	private final ReservationService reservationService;

	@Scheduled(fixedDelayString = "${app.reservation.auto-process-interval}")
	public void processOverdue() {
		reservationService.processOverdue();
	}

	@Scheduled(cron = "0 0 10 * * *", zone = "Asia/Seoul")
	public void remindTomorrow() {
		reservationService.remindTomorrow();
	}
}
