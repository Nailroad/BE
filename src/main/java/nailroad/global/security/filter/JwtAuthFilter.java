package nailroad.global.security.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.service.JwtService;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AccountType;
import nailroad.domain.user.repository.UserRepository;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.filter.OncePerRequestFilter;

/** SecurityConfig에서 직접 생성해 Security 필터 체인에만 넣는다. (빈으로 등록하지 않음) */
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

	/** 관리자 토큰으로 인증했을 때의 principal. 회원(User)이 아니다. */
	public static final String ADMIN_PRINCIPAL = "admin";

	private final JwtService jwtService;
	private final UserRepository userRepository;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String token = accessToken(request.getHeader(HttpHeaders.AUTHORIZATION));
		if (token != null && SecurityContextHolder.getContext().getAuthentication() == null) {
			try {
				Jwt jwt = jwtService.decode(token);
				if (jwtService.isAdmin(jwt)) {
					authenticateAdmin();
				} else {
					userRepository.findById(Long.valueOf(jwt.getSubject()))
						.filter(user -> user.getDeletedAt() == null)
						.ifPresentOrElse(
							this::authenticate,
							() -> request.setAttribute("authErrorCode", AuthErrorCode.USER_NOT_FOUND));
				}
			} catch (JwtException | NumberFormatException ignored) {
				SecurityContextHolder.clearContext();
				request.setAttribute("authErrorCode", AuthErrorCode.INVALID_ACCESS_TOKEN);
			}
		}
		chain.doFilter(request, response);
	}

	private String accessToken(String authorization) {
		if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
			return null;
		}
		return authorization.substring(7).trim();
	}

	/** 관리자 토큰은 회원을 조회하지 않고 관리자 권한만 붙인다. 회원 권한(ROLE_USER)이 없어 회원 API는 쓸 수 없다. */
	private void authenticateAdmin() {
		SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
			ADMIN_PRINCIPAL, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
	}

	private void authenticate(User user) {
		List<SimpleGrantedAuthority> authorities;
		if (!user.isOnboardingComplete()) {
			authorities = List.of(new SimpleGrantedAuthority("ROLE_ONBOARDING"));
		} else {
			String accountRole = user.getAccountType() == AccountType.SHOP_OWNER
				? "ROLE_SHOP_OWNER" : "ROLE_CUSTOMER";
			authorities = List.of(new SimpleGrantedAuthority("ROLE_USER"),
				new SimpleGrantedAuthority(accountRole));
		}
		var authentication = new UsernamePasswordAuthenticationToken(
			user, null, authorities);
		SecurityContextHolder.getContext().setAuthentication(authentication);
	}
}
