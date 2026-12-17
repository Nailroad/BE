package nailroad.domain.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record SendPhoneCodeRequest(@NotBlank @Pattern(regexp = "01[016789]-?\\d{3,4}-?\\d{4}") String phone) {
}
