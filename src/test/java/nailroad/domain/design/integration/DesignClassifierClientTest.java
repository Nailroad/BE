package nailroad.domain.design.integration;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.integration.DesignClassifierClient.DesignClassification;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class DesignClassifierClientTest {

	private static final String BASE_URL = "http://ai:8000";
	private static final String IMAGE_KEY = "designs/17/2b1f7a0e-3c4d-4e5f-8a9b-0c1d2e3f4a5b.jpg";

	private final RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
	private final DesignClassifierClient client = new DesignClassifierClient(builder.build());

	// 이미지 키와 디자인 이름을 분류 서버 형식으로 보내고 고른 코드를 읽는지 확인한다.
	@Test
	void sendsImageKeyAndNameAndReadsSelectedCodes() {
		server.expect(requestTo(BASE_URL + "/classify"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(content().json("""
				{"image_key":"%s","description":"밀키 누드 네일"}
				""".formatted(IMAGE_KEY), JsonCompareMode.STRICT))
			.andRespond(withSuccess("""
				{"style":["SYRUP"],"shape":["SQUOVAL"],"color":["NUDE"],
				 "hashtag":["PURE_NAIL","SIMPLE_NAIL"],"model":"gpt-6-luna","attempts":1}
				""", MediaType.APPLICATION_JSON));

		DesignClassification result = client.classify(IMAGE_KEY, "밀키 누드 네일");

		assertEquals(new DesignClassification(List.of("SYRUP"), List.of("SQUOVAL"), List.of("NUDE"),
			List.of("PURE_NAIL", "SIMPLE_NAIL"), "gpt-6-luna"), result);
		server.verify();
	}

	// 분류 서버(uvicorn)는 HTTP/2 전환 요청의 본문을 읽지 못하므로, 전환 헤더 없이 요청하는지 실제 HTTP로 확인한다.
	@Test
	void requestsWithoutHttp2Upgrade() throws IOException {
		AtomicReference<String> upgrade = new AtomicReference<>();
		HttpServer httpServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		httpServer.createContext("/classify", exchange -> {
			upgrade.set(exchange.getRequestHeaders().getFirst(HttpHeaders.UPGRADE));
			exchange.getResponseHeaders().set(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
			exchange.sendResponseHeaders(200, 0);
			exchange.getResponseBody().write("{}".getBytes());
			exchange.close();
		});
		httpServer.start();
		try {
			new DesignClassifierClient("http://127.0.0.1:" + httpServer.getAddress().getPort()).classify(IMAGE_KEY, "네일");
		} finally {
			httpServer.stop(0);
		}

		assertNull(upgrade.get());
	}

	// 분류 서버의 오류 상태를 사장님이 이해할 수 있는 등록 오류로 바꾸는지 확인한다.
	@ParameterizedTest
	@CsvSource({
		"NOT_FOUND, IMAGE_NOT_FOUND",
		"UNPROCESSABLE_CONTENT, INVALID_IMAGE",
		"BAD_GATEWAY, CLASSIFICATION_FAILED",
		"INTERNAL_SERVER_ERROR, CLASSIFICATION_FAILED",
		"SERVICE_UNAVAILABLE, CLASSIFIER_UNAVAILABLE"
	})
	void mapsClassifierErrorStatuses(HttpStatus status, DesignErrorCode expected) {
		server.expect(requestTo(BASE_URL + "/classify")).andRespond(withStatus(status));

		CustomException exception = assertThrows(CustomException.class, () -> client.classify(IMAGE_KEY, "네일"));

		assertEquals(expected, exception.getErrorCode());
	}

	// 분류 서버가 응답하지 않으면 다시 시도하지 않고 사용할 수 없음으로 처리하는지 확인한다.
	@Test
	void treatsTimeoutsAsUnavailableWithoutRetrying() {
		server.expect(requestTo(BASE_URL + "/classify"))
			.andRespond(withException(new SocketTimeoutException("classify timed out")));

		CustomException exception = assertThrows(CustomException.class, () -> client.classify(IMAGE_KEY, "네일"));

		assertEquals(DesignErrorCode.CLASSIFIER_UNAVAILABLE, exception.getErrorCode());
		server.verify();
	}

	// 응답 헤더를 받은 뒤 본문을 읽다가 시간이 지나도 사용할 수 없음으로 처리하는지 확인한다.
	@Test
	void treatsBodyReadTimeoutsAsUnavailable() {
		InputStream stalledBody = new InputStream() {
			@Override
			public int read() throws IOException {
				throw new SocketTimeoutException("body read timed out");
			}
		};
		server.expect(requestTo(BASE_URL + "/classify")).andRespond(request -> {
			MockClientHttpResponse response = new MockClientHttpResponse(stalledBody, HttpStatus.OK);
			response.getHeaders().set(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
			return response;
		});

		CustomException exception = assertThrows(CustomException.class, () -> client.classify(IMAGE_KEY, "네일"));

		assertEquals(DesignErrorCode.CLASSIFIER_UNAVAILABLE, exception.getErrorCode());
	}

	// 응답 형식이 틀리면 분류 실패로 처리하는지 확인한다.
	@Test
	void treatsMalformedResponsesAsClassificationFailures() {
		server.expect(requestTo(BASE_URL + "/classify"))
			.andRespond(withSuccess("{\"style\":", MediaType.APPLICATION_JSON));

		CustomException exception = assertThrows(CustomException.class, () -> client.classify(IMAGE_KEY, "네일"));

		assertEquals(DesignErrorCode.CLASSIFICATION_FAILED, exception.getErrorCode());
	}

	// 분류 서버 주소가 없으면 요청하지 않고 사용할 수 없음으로 처리하는지 확인한다.
	@Test
	void refusesWhenServerUrlIsNotConfigured() {
		DesignClassifierClient unconfigured = new DesignClassifierClient("");

		CustomException exception = assertThrows(CustomException.class,
			() -> unconfigured.classify(IMAGE_KEY, "네일"));

		assertEquals(DesignErrorCode.CLASSIFIER_UNAVAILABLE, exception.getErrorCode());
	}
}
