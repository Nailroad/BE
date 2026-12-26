package nailroad.global.config;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.firebase.messaging.FirebaseMessaging;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 지표 주소(/actuator/prometheus)를 수집기만 읽을 수 있는지 실제 설정으로 확인한다. */
@SpringBootTest(properties = {"spring.jpa.hibernate.ddl-auto=none", "app.metrics.password=test-password"})
@AutoConfigureMockMvc
class MetricsEndpointTest {

	private static final String PATH = "/actuator/prometheus";

	@MockitoBean
	private FirebaseMessaging firebaseMessaging;

	@Autowired
	private MockMvc mockMvc;

	@Test
	void showsMetricsOnlyWithPassword() throws Exception {
		mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
		mockMvc.perform(getMetrics("wrong")).andExpect(status().isUnauthorized());
		mockMvc.perform(getMetrics("test-password"))
			.andExpect(status().isOk())
			.andExpect(content().string(containsString("jvm_memory_used_bytes")));
	}

	@Test
	void keepsHealthOpenWithoutPassword() throws Exception {
		mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
	}

	@Nested
	@TestPropertySource(properties = "app.metrics.password=")
	class WithoutPasswordSetting {

		@Test
		void blocksEveryone() throws Exception {
			mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
			mockMvc.perform(getMetrics("")).andExpect(status().isUnauthorized());
		}
	}

	private static MockHttpServletRequestBuilder getMetrics(String password) {
		return get(PATH).header(HttpHeaders.AUTHORIZATION, "Basic " + HttpHeaders.encodeBasicAuth("alloy", password, null));
	}
}
