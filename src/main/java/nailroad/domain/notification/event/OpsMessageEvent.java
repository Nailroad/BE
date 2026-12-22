package nailroad.domain.notification.event;

/** 운영팀이 처리할 일이 생겼음을 알리는 메시지. 고객 이름, 전화번호, 계좌 같은 개인정보는 담지 않는다. */
public record OpsMessageEvent(String content) {
}
