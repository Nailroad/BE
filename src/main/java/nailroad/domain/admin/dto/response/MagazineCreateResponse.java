package nailroad.domain.admin.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record MagazineCreateResponse(@Schema(description = "등록한 매거진 ID", example = "1") Long magazineId) {
}
