package nailroad.global.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/** 서비스 계정 키로 FCM 발송 객체를 만든다. */
@Configuration
public class FirebaseConfig {

	@Bean
	public FirebaseMessaging firebaseMessaging(@Value("${app.firebase.credentials-base64}") String credentialsBase64)
		throws IOException {
		if (!StringUtils.hasText(credentialsBase64)) {
			throw new IllegalStateException("FIREBASE_CREDENTIALS_BASE64에 Firebase 서비스 계정 키를 설정해 주세요.");
		}
		byte[] credentials = Base64.getDecoder().decode(credentialsBase64.trim());
		FirebaseOptions options = FirebaseOptions.builder()
			.setCredentials(GoogleCredentials.fromStream(new ByteArrayInputStream(credentials)))
			.build();
		FirebaseApp app = FirebaseApp.getApps().isEmpty() ? FirebaseApp.initializeApp(options) : FirebaseApp.getInstance();
		return FirebaseMessaging.getInstance(app);
	}
}
