package nailroad.domain.design.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import nailroad.domain.design.dto.DesignRecommendationResponse;
import nailroad.domain.design.dto.DesignSearchResponse;
import nailroad.domain.design.service.DesignService;
import nailroad.domain.user.entity.User;
import nailroad.global.handler.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class DesignRecommendationControllerTest {

	private final DesignService service = mock(DesignService.class);
	// 같은 컨트롤러의 상세 조회(/{designId})가 아니라 추천 조회로 연결되는지도 함께 확인한다.
	private final MockMvc mockMvc = MockMvcBuilders
		.standaloneSetup(new DesignController(service))
		.setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
		.setControllerAdvice(new GlobalExceptionHandler())
		.build();

	@AfterEach
	void clearAuthentication() {
		SecurityContextHolder.clearContext();
	}

	// GET /api/v1/designs/recommendations가 로그인한 사용자 ID와 cursor, size로 맞춤형 네일 목록을 응답하는지 확인한다.
	@Test
	void getsRecommendationsOfAuthenticatedUser() throws Exception {
		User user = mock(User.class);
		when(user.getId()).thenReturn(7L);
		SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
		when(service.getRecommendations(7L, "2-9", "5")).thenReturn(new DesignRecommendationResponse(List.of(
			new DesignSearchResponse.Item(3L, 1L, "봄 네일", "https://images.example.com/designs/1.jpg", 300, 400,
				List.of(), List.of(), List.of(), true)), 5, true, "1-3"));

		mockMvc.perform(get("/api/v1/designs/recommendations").param("cursor", "2-9").param("size", "5"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.items[0].designId").value(3))
			.andExpect(jsonPath("$.result.items[0].isLiked").value(true))
			.andExpect(jsonPath("$.result.hasNext").value(true))
			.andExpect(jsonPath("$.result.nextCursor").value("1-3"));
	}

	// 토큰 없이 요청하면 사용자 ID 없이 기본 size 20으로 조회하는지 확인한다.
	@Test
	void getsRecommendationsWithoutToken() throws Exception {
		when(service.getRecommendations(null, null, "20"))
			.thenReturn(new DesignRecommendationResponse(List.of(), 20, false, null));

		mockMvc.perform(get("/api/v1/designs/recommendations"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.size").value(20));
	}
}
