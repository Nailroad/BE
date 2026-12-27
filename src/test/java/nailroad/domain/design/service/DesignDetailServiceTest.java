package nailroad.domain.design.service;

import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.DesignDetailResponse;
import nailroad.domain.design.dto.response.FilterItem;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignFilter;
import nailroad.domain.design.entity.FilterOption;
import nailroad.domain.design.enums.FilterType;
import nailroad.domain.design.enums.HashtagGroup;
import nailroad.domain.design.repository.DesignFilterRepository;
import nailroad.domain.design.repository.DesignLikeRepository;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.design.repository.DesignSearchRepository;
import nailroad.domain.design.repository.FilterOptionRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DesignDetailServiceTest {
    private final DesignRepository designs = mock(DesignRepository.class);
    private final DesignFilterRepository designFilters = mock(DesignFilterRepository.class);
    private final DesignLikeRepository likes = mock(DesignLikeRepository.class);
    private final CloudFrontImageUrlService images = mock(CloudFrontImageUrlService.class);
    private final DesignService service = new DesignService(designs, mock(DesignSearchRepository.class),
            designFilters, likes, mock(FilterOptionRepository.class), images, mock(UserRepository.class),
            mock(ShopRepository.class));

    @Test
    void returnsExposedFiltersByTypeInDisplayOrder() {
        Design design = design();
        FilterOption syrup = DesignServiceTest.option(1L, FilterType.STYLE, "SYRUP", "시럽", null, true, 3);
        FilterOption squoval = DesignServiceTest.option(2L, FilterType.SHAPE, "SQUOVAL", "스퀘어오벌", null, true, 1);
        FilterOption pink = DesignServiceTest.option(3L, FilterType.COLOR, "PINK", "핑크", null, true, 1);
        FilterOption wedding = DesignServiceTest.option(4L, FilterType.HASHTAG, "WEDDING_NAIL", "#웨딩네일",
                HashtagGroup.OCCASION, true, 30);
        FilterOption soft = DesignServiceTest.option(5L, FilterType.HASHTAG, "SOFT_NAIL", "#여리여리네일",
                HashtagGroup.MOOD, true, 1);
        FilterOption cherry = DesignServiceTest.option(6L, FilterType.HASHTAG, "CHERRY_BLOSSOM_NAIL", "#벚꽃네일",
                HashtagGroup.SEASON, false, 43);
        when(designs.findByIdAndVisibleTrueAndDeletedAtIsNull(87L)).thenReturn(Optional.of(design));
        List<DesignFilter> attachedFilters = List.of(
                DesignServiceTest.attached(design, wedding), DesignServiceTest.attached(design, cherry),
                DesignServiceTest.attached(design, pink), DesignServiceTest.attached(design, soft),
                DesignServiceTest.attached(design, squoval), DesignServiceTest.attached(design, syrup));
        when(designFilters.findByDesign_IdIn(List.of(87L))).thenReturn(attachedFilters);
        when(images.readUrl("designs/87.jpg")).thenReturn("https://images.example.com/designs/87.jpg");
        when(likes.countByDesign_Id(87L)).thenReturn(134L);
        when(likes.findLikedDesignIds(7L, List.of(87L))).thenReturn(List.of(87L));

        DesignDetailResponse response = service.getDetail(7L, 87L);

        assertEquals(87L, response.designId());
        assertEquals(5L, response.shopId());
        assertEquals("네일로드", response.shopName());
        assertEquals("서울시 강남구", response.shopAddress());
        assertEquals("핑크 프렌치 네일", response.name());
        assertEquals("https://images.example.com/designs/87.jpg", response.designImageUrl());
        assertEquals(900, response.imageWidth());
        assertEquals(1200, response.imageHeight());
        assertEquals(List.of(new FilterItem("SYRUP", "시럽")), response.styles());
        assertEquals(List.of(new FilterItem("SQUOVAL", "스퀘어오벌")), response.shapes());
        assertEquals(List.of(new FilterItem("PINK", "핑크")), response.colors());
        assertEquals(List.of(new FilterItem("SOFT_NAIL", "#여리여리네일"), new FilterItem("WEDDING_NAIL", "#웨딩네일")),
                response.hashtags());
        assertEquals(134L, response.likeCount());
        assertTrue(response.isLiked());
    }

    @Test
    void returnsEmptyFiltersAndFalseLiked() {
        Design design = design();
        when(designs.findByIdAndVisibleTrueAndDeletedAtIsNull(87L)).thenReturn(Optional.of(design));
        when(designFilters.findByDesign_IdIn(List.of(87L))).thenReturn(List.of());

        DesignDetailResponse response = service.getDetail(null, 87L);

        assertEquals(List.of(), response.styles());
        assertEquals(List.of(), response.hashtags());
        assertEquals(0L, response.likeCount());
        assertFalse(response.isLiked());
        verify(likes, never()).findLikedDesignIds(any(), any());
    }

    @Test
    void rejectsInvalidId() {
        CustomException badRequest = assertThrows(CustomException.class,
                () -> service.getDetail(null, 0L));

        assertEquals(DesignErrorCode.INVALID_DESIGN_ID, badRequest.getErrorCode());
        verifyNoInteractions(designs, designFilters, likes, images);
    }

    @Test
    void returnsNotFoundForUnknownDesign() {
        when(designs.findByIdAndVisibleTrueAndDeletedAtIsNull(87L)).thenReturn(Optional.empty());

        CustomException exception = assertThrows(CustomException.class,
                () -> service.getDetail(null, 87L));

        assertEquals(DesignErrorCode.DESIGN_NOT_FOUND, exception.getErrorCode());
        verifyNoInteractions(designFilters, likes, images);
    }

    private Design design() {
        Design design = mock(Design.class);
        Shop shop = mock(Shop.class);
        when(design.getId()).thenReturn(87L);
        when(design.getShop()).thenReturn(shop);
        when(shop.getId()).thenReturn(5L);
        when(shop.getShopName()).thenReturn("네일로드");
        when(shop.getShopAddress()).thenReturn("서울시 강남구");
        when(design.getName()).thenReturn("핑크 프렌치 네일");
        when(design.getDesignImageUrl()).thenReturn("designs/87.jpg");
        when(design.getImageWidth()).thenReturn(900);
        when(design.getImageHeight()).thenReturn(1200);
        return design;
    }

}
