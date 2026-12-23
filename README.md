# Nailroad BE

## 서비스 소개

네일로드는 원하는 네일 디자인을 찾고, 네일샵에 견적을 요청해 시술을 예약하는 서비스입니다.

## 기술 스택

- Java 21
- Spring Boot 4.1.2 · Spring MVC
- Spring Data JPA · PostgreSQL
- Gradle Wrapper 9.8.2
- SpringDoc OpenAPI 3.2.0

## 로컬 실행

필수 환경변수를 셸에 지정한 뒤 `./gradlew bootRun`을 실행합니다. `bootRun`은 `.env`를 읽지 않으므로, `.env`를 쓰려면 IntelliJ 실행 설정에 지정하거나 Docker Compose로 실행합니다.

| 필수 환경변수 | 설명 |
| --- | --- |
| `DB_URL` | JDBC URL (예: `jdbc:postgresql://localhost:5432/nailroad`) |
| `DB_USERNAME` | PostgreSQL 사용자 이름 |
| `DB_PASSWORD` | PostgreSQL 비밀번호 |
| `AWS_REGION` | S3 버킷 리전 (예: `ap-northeast-2`) |
| `S3_BUCKET` | 이미지 S3 버킷 이름 |
| `CLOUDFRONT_BASE_URL` | 이미지 CloudFront 주소 |
| `KAKAO_REST_API_KEY` | 카카오 로그인 REST API 키 |
| `KAKAO_CLIENT_SECRET` | 카카오 로그인 Client Secret |
| `JWT_SECRET` | JWT 서명 키 (32바이트 이상) |
| `FIREBASE_CREDENTIALS_BASE64` | Firebase 서비스 계정 키 JSON을 base64 한 줄로 인코딩한 값 |

| 선택 환경변수 | 기본값 |
| --- | --- |
| `KAKAO_REDIRECT_URI` | `http://localhost:8080/auth/kakao/callback` |
| `JUSO_SEARCH_API_KEY`, `JUSO_COORDINATE_API_KEY` | 없음 (도로명주소 검색·좌표 API 키) |
| `DISCORD_OPS_WEBHOOK_URL` | 없음 (운영팀 디스코드 웹훅 주소, 비우면 보내지 않음) |
| `AI_SERVER_URL` | 없음 (디자인 분류 서버 주소, 비우면 디자인 등록이 503으로 실패) |
| `AUTH_COOKIE_SECURE` | `false` |
| `AUTH_COOKIE_SAME_SITE` | `Lax` |
| `AUTH_SUCCESS_REDIRECT` | `/api/v1/auth/login-complete` |
| `AUTH_FAILURE_REDIRECT` | `/api/v1/auth/login-failed` |
| `PHONE_VERIFICATION_MODE` | `disabled` |

디자인 이미지의 `design_image_url`에는 URL 대신 S3 객체 키(예: `designs/example.jpg`)를 저장합니다. 목록과 상세 응답의 `designImageUrl`은 15분 동안 유효한 읽기용 Presigned URL입니다. 실행 환경에는 AWS 기본 자격 증명 체인으로 S3 객체 읽기 권한을 제공해야 합니다.

GitHub Actions의 CI/CD 테스트에는 repository variable `AWS_REGION`, `S3_BUCKET`을 설정합니다. 운영 컨테이너에는 서버의 `.env`에 같은 값이 필요합니다. 배포용 `compose-prod.yaml`이 이 값을 컨테이너에 전달합니다.

`FIREBASE_CREDENTIALS_BASE64`는 `base64 -i key.json | tr -d '\n'`으로 만듭니다. 테스트는 FCM 발송 객체를 mock으로 대신하므로 이 값 없이 실행됩니다.

`./gradlew test`도 위 환경변수로 PostgreSQL에 연결합니다. 테스트에서는 스키마 자동 변경을 끕니다.

## 운영 배포 필수 환경변수

아래 값이 서버의 `.env`에 없으면 `compose-prod.yaml` 검증 단계에서 배포가 중단됩니다. 기존 컨테이너는 계속 실행되므로, 값을 추가한 뒤 다시 배포합니다. 로컬에서는 비워도 실행되지만, 관리자 로그인이 항상 실패하고 예약금 계좌는 빈 값으로 내려갑니다.

| 변수 | 설명 |
| --- | --- |
| `ADMIN_LOGIN_ID` | 관리자 페이지 로그인 아이디 |
| `ADMIN_PASSWORD_HASH` | 관리자 비밀번호의 BCrypt 해시. `$`가 들어 있으므로 작은따옴표로 감쌉니다. |
| `DEPOSIT_ACCOUNT_BANK_NAME` | 예약금 입금 계좌 은행명 |
| `DEPOSIT_ACCOUNT_NUMBER` | 예약금 입금 계좌번호 |
| `DEPOSIT_ACCOUNT_HOLDER` | 예약금 입금 계좌 예금주 |

`ADMIN_PASSWORD_HASH`는 다음 명령으로 만듭니다.

```bash
htpasswd -bnBC 10 "" '비밀번호' | tr -d ':\n'; echo
```

```dotenv
ADMIN_PASSWORD_HASH='$2y$10$...'
```

## 팀원

| [구동현](https://github.com/9dongs) | [Seoyoung Park](https://github.com/Mymyseoyoung) |
| :---: | :---: |
| <a href="https://github.com/9dongs"><img src="https://avatars.githubusercontent.com/u/144160177?v=4" width="120" alt="구동현 GitHub 프로필" /></a> | <a href="https://github.com/Mymyseoyoung"><img src="https://avatars.githubusercontent.com/u/162325695?v=4" width="120" alt="Seoyoung Park GitHub 프로필" /></a> |
| Backend Developer | Backend Developer |
| [@9dongs](https://github.com/9dongs) | [@Mymyseoyoung](https://github.com/Mymyseoyoung) |
