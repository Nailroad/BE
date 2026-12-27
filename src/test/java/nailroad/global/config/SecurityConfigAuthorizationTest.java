package nailroad.global.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/** 계정 유형별로 사장님 전용 경로(/api/v1/owner/**)와 관리자 경로(/api/v1/admin/**)에 들어갈 수 있는지 확인한다. */
@SpringJUnitWebConfig(SecurityConfigAuthorizationTest.Config.class)
class SecurityConfigAuthorizationTest {

	/** 테스트 요청에 붙일 권한 목록. JwtAuthFilter가 토큰으로 붙이는 권한을 대신한다. */
	private static final String ROLES_HEADER = "X-Test-Roles";

	@Autowired
	private WebApplicationContext context;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
			.addFilter(context.getBean("springSecurityFilterChain", Filter.class))
			.build();
	}

	@Test
	void allowsShopOwnerOnOwnerPaths() throws Exception {
		mockMvc.perform(get("/api/v1/owner/reservations").header(ROLES_HEADER, "ROLE_USER,ROLE_SHOP_OWNER"))
			.andExpect(status().isOk());
	}

	@Test
	void forbidsCustomerOnOwnerPaths() throws Exception {
		mockMvc.perform(get("/api/v1/owner/reservations").header(ROLES_HEADER, "ROLE_USER,ROLE_CUSTOMER"))
			.andExpect(status().isForbidden());
	}

	@Test
	void keepsOtherPathsOpenToCustomers() throws Exception {
		mockMvc.perform(get("/api/v1/reservations/current").header(ROLES_HEADER, "ROLE_USER,ROLE_CUSTOMER"))
			.andExpect(status().isOk());
	}

	@Test
	void allowsAdminOnAdminPaths() throws Exception {
		mockMvc.perform(get("/api/v1/admin/reservations").header(ROLES_HEADER, "ROLE_ADMIN"))
			.andExpect(status().isOk());
	}

	@ParameterizedTest
	@ValueSource(strings = {"ROLE_USER,ROLE_CUSTOMER", "ROLE_USER,ROLE_SHOP_OWNER", "ROLE_ONBOARDING"})
	void forbidsMembersOnAdminPaths(String roles) throws Exception {
		mockMvc.perform(get("/api/v1/admin/reservations").header(ROLES_HEADER, roles))
			.andExpect(status().isForbidden());
	}

	@Test
	void opensAdminLoginWithoutToken() throws Exception {
		mockMvc.perform(post("/api/v1/admin/auth/login")).andExpect(status().isOk());
	}

	// 관리자 토큰은 회원 정보가 필요한 경로(내 정보, 온보딩, 탈퇴, 일반 API)에 들어갈 수 없는지 확인한다.
	@Test
	void forbidsAdminOnMemberPaths() throws Exception {
		mockMvc.perform(get("/api/v1/auth/me").header(ROLES_HEADER, "ROLE_ADMIN")).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/onboarding/terms").header(ROLES_HEADER, "ROLE_ADMIN"))
			.andExpect(status().isForbidden());
		mockMvc.perform(delete("/api/v1/users/me").header(ROLES_HEADER, "ROLE_ADMIN")).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/reservations/current").header(ROLES_HEADER, "ROLE_ADMIN"))
			.andExpect(status().isForbidden());
	}

	// 이미지 업로드 URL은 회원과 관리자가 함께 쓰고, 로그인하지 않았거나 가입을 마치지 않은 회원은 쓸 수 없는지 확인한다.
	@Test
	void opensImageUploadToMembersAndAdmin() throws Exception {
		mockMvc.perform(post("/api/v1/images/presigned-url").header(ROLES_HEADER, "ROLE_ADMIN"))
			.andExpect(status().isOk());
		mockMvc.perform(post("/api/v1/images/presigned-url").header(ROLES_HEADER, "ROLE_USER,ROLE_CUSTOMER"))
			.andExpect(status().isOk());
		mockMvc.perform(post("/api/v1/images/presigned-url").header(ROLES_HEADER, "ROLE_ONBOARDING"))
			.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/v1/images/presigned-url")).andExpect(status().is4xxClientError());
	}

	// 가입을 마치지 않은 회원도 내 정보, 온보딩, 탈퇴 경로는 계속 쓸 수 있는지 확인한다.
	@Test
	void keepsOnboardingPathsOpenToOnboardingMembers() throws Exception {
		mockMvc.perform(get("/api/v1/auth/me").header(ROLES_HEADER, "ROLE_ONBOARDING")).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/onboarding/terms").header(ROLES_HEADER, "ROLE_ONBOARDING"))
			.andExpect(status().isOk());
		mockMvc.perform(delete("/api/v1/users/me").header(ROLES_HEADER, "ROLE_ONBOARDING"))
			.andExpect(status().isOk());
	}

	// 샵 리뷰 요약은 로그인하지 않아도 조회할 수 있는지 확인한다.
	@Test
	void opensShopReviewSummaryWithoutToken() throws Exception {
		mockMvc.perform(get("/api/v1/shops/3/reviews/summary")).andExpect(status().isOk());
	}

	// 샵 리뷰 목록은 로그인하지 않아도 조회할 수 있는지 확인한다.
	@Test
	void opensShopReviewListWithoutToken() throws Exception {
		mockMvc.perform(get("/api/v1/shops/3/reviews")).andExpect(status().isOk());
	}

	// 샵 디자인 목록은 로그인하지 않아도 조회할 수 있고, 사장님용 디자인 목록은 막는지 확인한다.
	@Test
	void opensShopDesignListWithoutToken() throws Exception {
		mockMvc.perform(get("/api/v1/shops/3/designs")).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/shops/3/designs/manage")).andExpect(status().isForbidden());
	}

	// 홈 배너와 매거진의 목록과 상세는 로그인하지 않아도 조회할 수 있는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {"/api/v1/events", "/api/v1/events/3", "/api/v1/magazines", "/api/v1/magazines/3"})
	void opensHomeContentsWithoutToken(String path) throws Exception {
		mockMvc.perform(get(path)).andExpect(status().isOk());
	}

	@Configuration
	@EnableWebMvc
	@EnableWebSecurity
	static class Config {

		@Bean
		SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
			http.csrf(csrf -> csrf.disable())
				.authorizeHttpRequests(SecurityConfig::configureAuthorization)
				.addFilterBefore(new RolesHeaderFilter(), AuthorizationFilter.class);
			return http.build();
		}

		@Bean
		StubController stubController() {
			return new StubController();
		}
	}

	@RestController
	static class StubController {

		@GetMapping({"/api/v1/owner/reservations", "/api/v1/reservations/current", "/api/v1/admin/reservations",
			"/api/v1/auth/me", "/api/v1/onboarding/terms", "/api/v1/shops/{shopId}/reviews", "/api/v1/shops/{shopId}/reviews/summary",
			"/api/v1/shops/{shopId}/designs", "/api/v1/shops/{shopId}/designs/manage",
			"/api/v1/events", "/api/v1/events/{eventId}", "/api/v1/magazines", "/api/v1/magazines/{magazineId}"})
		String ok() {
			return "ok";
		}

		@PostMapping({"/api/v1/admin/auth/login", "/api/v1/images/presigned-url"})
		String post() {
			return "ok";
		}

		@DeleteMapping("/api/v1/users/me")
		String withdraw() {
			return "ok";
		}
	}

	static class RolesHeaderFilter extends OncePerRequestFilter {

		@Override
		protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
			String roles = request.getHeader(ROLES_HEADER);
			if (roles != null) {
				List<SimpleGrantedAuthority> authorities = Arrays.stream(roles.split(","))
					.map(SimpleGrantedAuthority::new).toList();
				SecurityContextHolder.getContext()
					.setAuthentication(new UsernamePasswordAuthenticationToken("user", null, authorities));
			}
			try {
				chain.doFilter(request, response);
			} finally {
				SecurityContextHolder.clearContext();
			}
		}
	}
}
