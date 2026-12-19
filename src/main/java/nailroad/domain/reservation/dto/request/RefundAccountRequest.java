package nailroad.domain.reservation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RefundAccountRequest(
	@Schema(description = "환불 계좌 은행명", example = "국민은행")
	@NotBlank @Size(max = 50) String bankName,
	@Schema(description = "환불 계좌번호. 숫자만 입력합니다.", example = "12345678901234")
	@NotBlank @Pattern(regexp = "[0-9]{1,20}") String accountNumber,
	@Schema(description = "환불 계좌 예금주 (최대 30자)", example = "김민지")
	@NotBlank @Size(max = 30) String accountHolder
) {
}
