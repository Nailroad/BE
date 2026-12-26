package nailroad.domain.design.controller;

import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.DesignDetailResponse;
import nailroad.domain.design.dto.response.DesignFilterListResponse;
import nailroad.domain.design.service.DesignService;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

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
}
