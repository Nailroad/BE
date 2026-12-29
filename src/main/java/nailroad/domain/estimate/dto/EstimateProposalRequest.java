package nailroad.domain.estimate.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import nailroad.domain.estimate.enums.SlotTimeType;

@Schema(name = "EstimateProposalRequest")
public record EstimateProposalRequest(
	@Schema(description = "최종 제안 가격(원)", example = "68000")
	@NotNull @Positive @Max(10_000_000) Integer price,

	@Schema(description = "예상 소요 시간(분). 10분 단위, 10분~12시간", example = "90")
	@NotNull @Min(10) @Max(720) Integer durationMinutes,

	@Schema(description = "예약 가능 일정. 고객 희망 날짜 중 가능한 날짜만, 날짜마다 시간 무관(ANY) 하나 또는 "
		+ "겹치지 않는 시간 지정(RANGE) 여러 개를 보냅니다.")
	@NotEmpty @Size(max = EstimateCreateRequest.MAX_PREFERRED_SLOTS) List<@NotNull @Valid Schedule> schedules
) {

	@JsonIgnore
	@AssertTrue(message = "예상 소요 시간은 10분 단위로 입력해 주세요.")
	public boolean isDurationStepValid() {
		return durationMinutes == null || durationMinutes % 10 == 0;
	}

	@Schema(name = "EstimateProposalSchedule")
	public record Schedule(
		@Schema(description = "고객 희망 날짜 중 하나", example = "2026-12-19")
		@NotNull @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate date,

		@Schema(description = "ANY(시간 무관: 그날 영업시간 전체) 또는 RANGE(시간 지정)", example = "RANGE")
		@NotNull SlotTimeType timeType,

		@Schema(type = "string", description = "RANGE일 때 시작 시간 (1시간 단위)", example = "13:00")
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm") LocalTime startTime,

		@Schema(type = "string", description = "RANGE일 때 종료 시간 (1시간 단위)", example = "15:00")
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm") LocalTime endTime,

		@Schema(description = "가능 디자이너 ID", example = "5")
		@NotNull @Positive Long designerId
	) {

		@JsonIgnore
		@AssertTrue(message = "시간 무관이면 시간을 비우고, 시간 지정이면 시작 시간이 종료 시간보다 빨라야 합니다.")
		public boolean isTimeRangeValid() {
			if (timeType == null) {
				return true;
			}
			if (timeType == SlotTimeType.ANY) {
				return startTime == null && endTime == null;
			}
			return startTime != null && endTime != null && startTime.isBefore(endTime);
		}
	}
}
