package nailroad.domain.notification.integration;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import nailroad.domain.notification.event.OpsMessageEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.client.RestClient;

@Slf4j
@Component
public class OpsDiscordNotifier {

	private final String webhookUrl;
	private final RestClient restClient;

	@Autowired
	public OpsDiscordNotifier(@Value("${app.discord.ops-webhook-url:}") String webhookUrl) {
		this(webhookUrl, createRestClient());
	}

	OpsDiscordNotifier(String webhookUrl, RestClient restClient) {
		this.webhookUrl = webhookUrl;
		this.restClient = restClient;
	}

	/** 저장이 커밋된 뒤 비동기로 운영팀 디스코드에 보낸다. 웹훅 주소가 없으면 보내지 않고, 실패하면 로그만 남긴다. */
	@Async
	@TransactionalEventListener
	public void send(OpsMessageEvent event) {
		if (webhookUrl.isBlank()) {
			return;
		}
		try {
			restClient.post()
				.uri(URI.create(webhookUrl))
				// 샵 이름에 @everyone 같은 글자가 있어도 호출되지 않게 멘션을 모두 끈다.
				.body(Map.of(
					// 임베드 표시를 꺼둔 사람도 어떤 알림인지 알 수 있게 제목은 카드 밖에 둔다.
					"content", "**" + event.title() + "**",
					"embeds", List.of(Embed.from(event)),
					"allowed_mentions", Map.of("parse", List.of())))
				.retrieve()
				.toBodilessEntity();
		} catch (RuntimeException exception) {
			// 예외 원문에는 토큰이 포함된 웹훅 주소가 있을 수 있어 종류만 남긴다.
			log.warn("운영팀 디스코드 알림을 보내지 못했습니다. ({})", exception.getClass().getSimpleName());
		}
	}

	/** 디스코드 웹훅의 임베드(카드) 형식. 비어 있는 값은 보내지 않는다. */
	@JsonInclude(JsonInclude.Include.NON_EMPTY)
	private record Embed(String title, String description, int color, List<OpsMessageEvent.Field> fields) {

		private static Embed from(OpsMessageEvent event) {
			return new Embed(event.shopName(), event.description(), event.color(), event.fields());
		}
	}

	private static RestClient createRestClient() {
		Duration timeout = Duration.ofSeconds(5);
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
			HttpClient.newBuilder().connectTimeout(timeout).build());
		requestFactory.setReadTimeout(timeout);
		return RestClient.builder().requestFactory(requestFactory).build();
	}
}
