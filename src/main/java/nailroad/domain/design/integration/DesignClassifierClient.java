package nailroad.domain.design.integration;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * AI 분류 서버(Nailroad/AI)에 디자인 이미지 분류를 요청한다.
 * 분류 서버는 같은 S3 버킷에서 이미지를 읽어 DB의 분류 기준으로 스타일·쉐입·컬러·해시태그 코드를 고른다.
 */
@Slf4j
@Component
public class DesignClassifierClient {

	/** 분류 서버는 응답 형식이 틀리면 최대 3번까지 다시 묻는다. 한 번에 3~6초 걸려 여유 있게 둔다. */
	private static final Duration READ_TIMEOUT = Duration.ofSeconds(60);
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);

	private final RestClient restClient;

	@Autowired
	public DesignClassifierClient(@Value("${app.ai.base-url:}") String baseUrl) {
		this(baseUrl.isBlank() ? null : createRestClient(baseUrl));
	}

	DesignClassifierClient(RestClient restClient) {
		this.restClient = restClient;
	}

	public DesignClassification classify(String imageKey, String description) {
		if (restClient == null) {
			log.warn("AI 분류 서버 주소(AI_SERVER_URL)가 설정되지 않았습니다.");
			throw new CustomException(DesignErrorCode.CLASSIFIER_UNAVAILABLE);
		}

		DesignClassification result;
		try {
			result = restClient.post()
				.uri("/classify")
				.contentType(MediaType.APPLICATION_JSON)
				.body(new ClassifyRequest(imageKey, description))
				.retrieve()
				.body(DesignClassification.class);
		} catch (RestClientResponseException exception) {
			throw toCustomException(exception.getStatusCode().value());
		} catch (ResourceAccessException exception) {
			log.warn("AI 분류 서버에 연결하지 못했습니다. ({})", exception.getClass().getSimpleName());
			throw new CustomException(DesignErrorCode.CLASSIFIER_UNAVAILABLE);
		} catch (RestClientException exception) {
			// 응답 본문을 읽다가 끊기거나 시간이 지나면 연결 실패와 같이 본다. 형식이 틀린 응답만 분류 실패다.
			if (isBodyReadFailure(exception)) {
				log.warn("AI 분류 서버 응답을 끝까지 받지 못했습니다. ({})", exception.getClass().getSimpleName());
				throw new CustomException(DesignErrorCode.CLASSIFIER_UNAVAILABLE);
			}
			log.warn("AI 분류 서버 응답을 읽지 못했습니다. ({})", exception.getClass().getSimpleName());
			throw new CustomException(DesignErrorCode.CLASSIFICATION_FAILED);
		}
		if (result == null) {
			throw new CustomException(DesignErrorCode.CLASSIFICATION_FAILED);
		}
		return result;
	}

	private static boolean isBodyReadFailure(RestClientException exception) {
		for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) {
			// JSON 해석 오류도 IOException일 수 있어, 메시지 변환 단계의 예외는 형식 오류로 둔다.
			if (cause instanceof HttpMessageConversionException) {
				return false;
			}
			if (cause instanceof IOException) {
				return true;
			}
		}
		return false;
	}

	private static CustomException toCustomException(int status) {
		return switch (status) {
			case 404 -> new CustomException(DesignErrorCode.IMAGE_NOT_FOUND);
			case 422 -> new CustomException(DesignErrorCode.INVALID_IMAGE);
			case 503 -> {
				log.warn("AI 분류 서버가 분류 기준을 읽지 못했습니다. (503)");
				yield new CustomException(DesignErrorCode.CLASSIFIER_UNAVAILABLE);
			}
			default -> {
				log.warn("AI 분류 서버가 분류에 실패했습니다. ({})", status);
				yield new CustomException(DesignErrorCode.CLASSIFICATION_FAILED);
			}
		};
	}

	/** 분류 서버(uvicorn)는 HTTP/2 전환 요청의 본문을 읽지 못하므로, HTTP/1.1로 요청한다. */
	private static RestClient createRestClient(String baseUrl) {
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
			HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(CONNECT_TIMEOUT).build());
		requestFactory.setReadTimeout(READ_TIMEOUT);
		return RestClient.builder()
			.baseUrl(baseUrl)
			.requestFactory(requestFactory)
			.build();
	}

	private record ClassifyRequest(
		@JsonProperty("image_key") String imageKey,
		String description
	) {
	}

	/** 분류 서버가 고른 코드. 코드는 filter_option.code와 같다. */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record DesignClassification(
		List<String> style,
		List<String> shape,
		List<String> color,
		List<String> hashtag,
		String model
	) {
	}
}
