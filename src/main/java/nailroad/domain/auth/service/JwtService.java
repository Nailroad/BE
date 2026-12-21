package nailroad.domain.auth.service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

	public static final Duration ACCESS_TOKEN_TTL = Duration.ofMinutes(30);
	public static final Duration ADMIN_TOKEN_TTL = Duration.ofHours(2);
	private static final String ISSUER = "nailroad";
	/** 관리자 토큰에만 넣는 표시. 회원 토큰은 subject가 회원 ID이고 이 값이 없다. */
	private static final String ROLE_CLAIM = "role";
	private static final String ADMIN_ROLE = "ADMIN";
	private final JwtEncoder encoder;
	private final JwtDecoder decoder;

	public JwtService(@Value("${app.jwt.secret}") String secret) {
		byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
		if (keyBytes.length < 32) {
			throw new IllegalArgumentException("JWT_SECRET must be at least 32 bytes");
		}
		SecretKey key = new SecretKeySpec(keyBytes, "HmacSHA256");
		this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
		NimbusJwtDecoder jwtDecoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
		jwtDecoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
		this.decoder = jwtDecoder;
	}

	public String issue(Long userId) {
		Instant now = Instant.now();
		return encode(JwtClaimsSet.builder()
			.issuer(ISSUER)
			.subject(userId.toString())
			.issuedAt(now)
			.expiresAt(now.plus(ACCESS_TOKEN_TTL))
			.build());
	}

	/** 관리자 페이지용 토큰. 회원과 연결되지 않고, 만료되면 다시 로그인한다. */
	public String issueAdmin() {
		Instant now = Instant.now();
		return encode(JwtClaimsSet.builder()
			.issuer(ISSUER)
			.subject("admin")
			.claim(ROLE_CLAIM, ADMIN_ROLE)
			.issuedAt(now)
			.expiresAt(now.plus(ADMIN_TOKEN_TTL))
			.build());
	}

	public boolean isAdmin(Jwt jwt) {
		return ADMIN_ROLE.equals(jwt.getClaimAsString(ROLE_CLAIM));
	}

	private String encode(JwtClaimsSet claims) {
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	public Jwt decode(String token) {
		return decoder.decode(token);
	}
}
