package nailroad.domain.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import nailroad.domain.user.enums.AccountType;

public record CompleteOnboardingRequest(@NotNull AccountType accountType,
		@Schema(description = "이름. 앞뒤 공백은 제거합니다.", example = "김민지") @NotBlank @Size(max = 20) String name,
		@NotBlank @Pattern(regexp = "01[016789]-?\\d{3,4}-?\\d{4}") String phone,
		@NotEmpty List<@NotNull @Valid TermAgreement> agreements) {

	public record TermAgreement(@NotNull Long termId, @NotNull Boolean agreed) {
	}
}
