package nailroad.domain.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VerifyPhoneCodeRequest(@NotBlank @Pattern(regexp = "01[016789]-?\\d{3,4}-?\\d{4}") String phone,
		@NotBlank @Pattern(regexp = "\\d{6}") String code) {
}
