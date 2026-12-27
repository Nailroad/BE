package nailroad.domain.design.controller;

import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.DesignDetailResponse;
import nailroad.domain.design.dto.response.DesignFilterListResponse;
import nailroad.domain.design.service.DesignService;
import nailroad.domain.user.entity.User;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DesignControllerTest {
    private final DesignService service = mock(DesignService.class);
    private final DesignController controller = new DesignController(service);

    @Test
    void passesNumericDesignIdToService() {
        DesignDetailResponse detail = mock(DesignDetailResponse.class);
        when(service.getDetail(null, 87L)).thenReturn(detail);

        ApiResponse<DesignDetailResponse> response = controller.getDesign(null, "87");

        assertEquals("COMMON200", response.getCode());
        assertEquals("디자인 상세 정보를 조회했습니다.", response.getMessage());
        assertSame(detail, response.getResult());
        verify(service).getDetail(null, 87L);
    }

    @Test
    void rejectsNonNumericAndOverflowingDesignIdWithDesignCode() {
        CustomException nonNumeric = assertThrows(CustomException.class,
                () -> controller.getDesign(null, "abc"));
        CustomException overflowing = assertThrows(CustomException.class,
                () -> controller.getDesign(null, "999999999999999999999"));

        assertEquals(DesignErrorCode.INVALID_DESIGN_ID, nonNumeric.getErrorCode());
        assertEquals(DesignErrorCode.INVALID_DESIGN_ID, overflowing.getErrorCode());
        verifyNoInteractions(service);
    }

    @Test
    void returnsFilterList() {
        DesignFilterListResponse filters = mock(DesignFilterListResponse.class);
        when(service.getFilters()).thenReturn(filters);

        ApiResponse<DesignFilterListResponse> response = controller.getFilters();

        assertEquals("COMMON200", response.getCode());
        assertEquals("디자인 필터 목록을 조회했습니다.", response.getMessage());
        assertSame(filters, response.getResult());
    }

    // 샵 디자인 목록은 로그인하지 않아도 조회하고, 로그인했으면 그 회원의 좋아요 여부를 반영하는지 확인한다.
    @Test
    void getsShopDesignsWithOrWithoutLogin() throws Exception {
        User user = mock(User.class);
        when(user.getId()).thenReturn(7L);

        MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build()
                .perform(get("/api/v1/shops/17/designs")).andExpect(status().isOk());
        controller.getShopDesigns(user, 17L);

        verify(service).getShopDesigns(null, 17L);
        verify(service).getShopDesigns(7L, 17L);
    }
}
