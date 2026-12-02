package nailroad;

import com.google.firebase.messaging.FirebaseMessaging;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=none")
class NailroadApplicationTests {

	// Firebase 키 없이도 CI에서 전체 컨텍스트를 띄울 수 있도록 FCM 발송 객체를 대신한다.
	@MockitoBean
	private FirebaseMessaging firebaseMessaging;

	@Test
	void contextLoads() {
	}

}
