package nailroad.domain.reservation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record ReservationCreateRequest(
	@NotNull @Schema(description = "고객이 고른 견적 일정 ID", example = "1") Long estimateScheduleId,
	@NotNull @Schema(description = "시술 시작 시각 (한국 시간, 30분 단위)", type = "string", example = "2026-12-12T13:30:00")
	LocalDateTime startsAt
) {
}
