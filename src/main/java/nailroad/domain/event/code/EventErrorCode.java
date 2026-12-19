package nailroad.domain.event.code;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import nailroad.global.code.BaseErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum EventErrorCode implements BaseErrorCode {

	NOT_FOUND(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND404", "이벤트를 찾을 수 없습니다."),
	INVALID_PERIOD(HttpStatus.BAD_REQUEST, "EVENT_INVALID_PERIOD400", "노출 종료일은 시작일보다 빠를 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
