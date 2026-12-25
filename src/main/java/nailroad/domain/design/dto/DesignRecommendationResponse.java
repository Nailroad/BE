package nailroad.domain.design.dto;

import java.util.List;

public record DesignRecommendationResponse(List<DesignSearchResponse.Item> items, int size, boolean hasNext,
                                           String nextCursor) {
}
