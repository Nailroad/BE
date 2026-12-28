package nailroad.domain.notification.integration;

import java.net.SocketTimeoutException;
import nailroad.domain.notification.event.OpsMessageEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;

@ExtendWith(OutputCaptureExtension.class)
class OpsDiscordNotifierTest {

	private static final String WEBHOOK_URL = "https://discord.example/api/webhooks/1/secret-token";
	private static final OpsMessageEvent EVENT = OpsMessageEvent.depositCheckRequired(2L, "@everyone 네일",
		"12월 30일(수) 12:30", "12월 28일(월) 20:40 <t:1798458000:R>");

	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	// 제목은 카드 밖에, 나머지는 임베드로 보내고, 샵 이름에 @everyone이 있어도 채널 전체를 호출하지 않는지 확인한다.
	@Test
	void sendsMessageWithoutMentions() {
		server.expect(requestTo(WEBHOOK_URL)).andExpect(method(HttpMethod.POST))
			.andExpect(content().json("""
				{
				  "content": "**입금 확인이 필요해요**",
				  "embeds": [{
				    "title": "@everyone 네일",
				    "color": 16103485,
				    "fields": [
				      {"name": "예약 번호", "value": "2", "inline": true},
				      {"name": "시술", "value": "12월 30일(수) 12:30", "inline": true},
				      {"name": "입금 기한", "value": "12월 28일(월) 20:40 <t:1798458000:R>", "inline": false}
				    ]
				  }],
				  "allowed_mentions": {"parse": []}
				}
				""", JsonCompareMode.STRICT))
			.andRespond(withNoContent());

		notifier(WEBHOOK_URL).send(EVENT);

		server.verify();
	}

	// 발송에 실패하면 예외를 던지지 않고, 웹훅 주소가 빠진 로그만 남기는지 확인한다.
	@Test
	void logsFailureWithoutWebhookUrl(CapturedOutput output) {
		server.expect(requestTo(WEBHOOK_URL)).andRespond(withException(new SocketTimeoutException("timed out")));

		notifier(WEBHOOK_URL).send(EVENT);

		server.verify();
		assertTrue(output.getOut().contains("ResourceAccessException"));
		assertFalse(output.getAll().contains("secret-token"));
	}

	// 웹훅 주소를 설정하지 않으면 보내지 않는지 확인한다.
	@Test
	void skipsWhenWebhookUrlIsBlank() {
		notifier("").send(EVENT);

		server.verify();
	}

	private OpsDiscordNotifier notifier(String webhookUrl) {
		return new OpsDiscordNotifier(webhookUrl, builder.build());
	}
}
