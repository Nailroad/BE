package nailroad.domain.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record EventCreateResponse(@Schema(description = "등록한 배너 ID", example = "1") Long eventId) {
}
