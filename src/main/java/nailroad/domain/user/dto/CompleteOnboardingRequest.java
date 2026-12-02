package nailroad.domain.user.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import nailroad.domain.user.enums.AccountType;

public record CompleteOnboardingRequest(@NotNull AccountType accountType,
		@NotBlank @Pattern(regexp = "01[016789]-?\\d{3,4}-?\\d{4}") String phone,
		@NotEmpty List<@NotNull @Valid TermAgreement> agreements) {

	public record TermAgreement(@NotNull Long termId, @NotNull Boolean agreed) {
	}
}
