package nailroad.global.config;

import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.service.JwtService;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.security.filter.JwtAuthFilter;
import nailroad.global.security.handler.CustomAccessDenied;
import nailroad.global.security.handler.CustomEntryPoint;
import nailroad.global.security.handler.SocialLoginFailureHandler;
import nailroad.global.security.handler.SocialLoginSuccessHandler;
import nailroad.global.security.util.AuthCookieUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

	/**
	 * 브라우저가 자동으로 붙이는 인증 수단은 리프레시 토큰 쿠키(path=/api/v1/auth)뿐이다.
	 * Bearer 토큰 API는 공격자가 헤더를 만들 수 없어 CSRF 대상이 아니므로, 쿠키로 동작하는 엔드포인트만 보호한다.
	 */
	static final RequestMatcher CSRF_PROTECTED = new OrRequestMatcher(
		PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/reissue"),
		PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/logout"));

	/** 소셜 로그인 콜백 주소. *는 등록 ID(kakao, google)이며 각 콘솔에 등록한 Redirect URI와 같아야 한다. */
	static final String LOGIN_CALLBACK = "/auth/*/callback";

	private final SocialLoginSuccessHandler socialLoginSuccessHandler;
	private final SocialLoginFailureHandler socialLoginFailureHandler;
	private final CustomEntryPoint customEntryPoint;
	private final CustomAccessDenied customAccessDenied;
	private final JwtService jwtService;
	private final UserRepository userRepository;
	private final AuthCookieUtil authCookieUtil;

	/**
	 * spa(): XSRF-TOKEN 쿠키(JS에서 읽기 가능)를 발급하고, X-XSRF-TOKEN 헤더로 그 쿠키 값을 그대로 받는다.
	 * Swagger UI(springdoc.swagger-ui.csrf)와 axios가 쿠키 값을 헤더에 자동으로 실어 보내는 방식과 맞는다.
	 * XSRF-TOKEN 쿠키는 리프레시 토큰 쿠키와 같은 Secure·SameSite를 따른다. SameSite가 없으면 브라우저가 Lax로 보고,
	 * 프론트가 다른 사이트(예: 로컬 프론트 → 배포 API)일 때 /reissue 요청에 쿠키가 빠져 403이 난다.
	 */
	static void configureCsrf(CsrfConfigurer<HttpSecurity> csrf, AuthCookieUtil authCookieUtil) {
		CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
		repository.setCookieCustomizer(authCookieUtil::applySiteAttributes);
		csrf.spa().csrfTokenRepository(repository).requireCsrfProtectionMatcher(CSRF_PROTECTED);
	}

	/** 경로별 접근 권한. 테스트에서 같은 규칙을 그대로 쓰도록 분리했다. */
	static void configureAuthorization(
		AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry authorize) {
		authorize
			// 관리자 로그인만 열고, 나머지 관리자 경로는 관리자 토큰(ROLE_ADMIN)만 쓸 수 있다.
			.requestMatchers(HttpMethod.POST, "/api/v1/admin/auth/login").permitAll()
			.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
			// 가입 미완료(ROLE_ONBOARDING) 회원도 써야 하는 경로라 /api/v1/** 규칙보다 먼저 둔다.
			// 회원 정보가 필요한 경로라 관리자 토큰은 들어올 수 없다.
			.requestMatchers("/api/v1/auth/me", "/api/v1/onboarding/**").hasAnyRole("USER", "ONBOARDING")
			// 온보딩 도중 그만둔 회원도 소셜 로그인 때 저장된 정보를 지울 수 있게 탈퇴만 연다.
			.requestMatchers(HttpMethod.DELETE, "/api/v1/users/me").hasAnyRole("USER", "ONBOARDING")
			.requestMatchers("/api/v1/auth/**").permitAll()
			.requestMatchers(HttpMethod.GET, "/api/v1/designs/**", "/api/v1/events/**", "/api/v1/magazines/**")
				.permitAll()
			.requestMatchers(HttpMethod.GET, "/api/v1/shops", "/api/v1/shops/{shopId}",
				"/api/v1/shops/{shopId}/designs",
				"/api/v1/shops/{shopId}/reviews", "/api/v1/shops/{shopId}/reviews/summary").permitAll()
			// 관리자는 홈 배너와 매거진 이미지를 올린다. 용도별 권한은 ImageController에서 확인한다.
			.requestMatchers(HttpMethod.POST, "/api/v1/images/presigned-url").hasAnyRole("USER", "ADMIN")
			// 사장님 전용 경로. 고객 계정은 로그인했더라도 403으로 막는다.
			.requestMatchers("/api/v1/owner/**").hasRole("SHOP_OWNER")
			.requestMatchers("/api/v1/**").hasRole("USER")
			.anyRequest().permitAll();
	}

	/** 지표는 수집기(Alloy)만 Basic 인증으로 읽는다. 비밀번호를 설정하지 않으면 모두 막는다. */
	@Bean
	@Order(1)
	SecurityFilterChain metricsFilterChain(HttpSecurity http, @Value("${app.metrics.password:}") String password)
		throws Exception {
		UserDetails collector = User.withUsername("alloy")
			.password("{noop}" + password)
			.disabled(password.isBlank())
			.build();
		http
			.securityMatcher("/actuator/prometheus/**")
			.authenticationManager(new ProviderManager(
				new DaoAuthenticationProvider(new InMemoryUserDetailsManager(collector))))
			.authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.httpBasic(Customizer.withDefaults());
		return http.build();
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http
			// CORS 허용 범위는 CorsConfig(WebMvcConfigurer) 한 곳에서 관리하고, Security는 그 설정을 그대로 쓴다.
			.cors(Customizer.withDefaults())
			.authorizeHttpRequests(SecurityConfig::configureAuthorization)
			.exceptionHandling(exceptions -> exceptions
				.authenticationEntryPoint(customEntryPoint)
				.accessDeniedHandler(customAccessDenied))
			.csrf(csrf -> configureCsrf(csrf, authCookieUtil))
			.oauth2Login(oauth2 -> oauth2
				.redirectionEndpoint(redirection -> redirection.baseUri(LOGIN_CALLBACK))
				.successHandler(socialLoginSuccessHandler)
				.failureHandler(socialLoginFailureHandler))
			// 빈으로 등록하지 않아야 서블릿 필터로 중복 등록되지 않고, @WebMvcTest 슬라이스에도 끌려가지 않는다.
			.addFilterBefore(new JwtAuthFilter(jwtService, userRepository), UsernamePasswordAuthenticationFilter.class);
		return http.build();
	}
}
