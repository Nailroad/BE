package nailroad.domain.magazine.code;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import nailroad.global.code.BaseErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum MagazineErrorCode implements BaseErrorCode {

	NOT_FOUND(HttpStatus.NOT_FOUND, "MAGAZINE_NOT_FOUND404", "매거진을 찾을 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
