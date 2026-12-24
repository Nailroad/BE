package nailroad.domain.design.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import nailroad.domain.design.dto.response.FilterItem;
import java.util.List;

public record DesignSearchResponse(List<Item> items, int size, boolean hasNext, Long nextCursor, long totalCount) {
    public record Item(Long designId, Long shopId, String name, String designImageUrl,
                       @JsonProperty("image_width") Integer imageWidth,
                       @JsonProperty("image_height") Integer imageHeight,
                       @Schema(description = "스타일") List<FilterItem> styles,
                       @Schema(description = "쉐입") List<FilterItem> shapes,
                       @Schema(description = "메인 컬러") List<FilterItem> colors,
                       boolean isLiked) {
    }
}
