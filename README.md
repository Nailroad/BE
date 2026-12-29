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
| `GOOGLE_CLIENT_ID` | 구글 로그인 OAuth 클라이언트 ID |
| `GOOGLE_CLIENT_SECRET` | 구글 로그인 OAuth 클라이언트 보안 비밀번호 |
| `JWT_SECRET` | JWT 서명 키 (32바이트 이상) |
| `FIREBASE_CREDENTIALS_BASE64` | Firebase 서비스 계정 키 JSON을 base64 한 줄로 인코딩한 값 |

| 선택 환경변수 | 기본값 |
| --- | --- |
| `KAKAO_REDIRECT_URI` | `http://localhost:8080/auth/kakao/callback` |
| `GOOGLE_REDIRECT_URI` | `http://localhost:8080/auth/google/callback` |
| `JUSO_SEARCH_API_KEY`, `JUSO_COORDINATE_API_KEY` | 없음 (도로명주소 검색·좌표 API 키) |
| `DISCORD_OPS_WEBHOOK_URL` | 없음 (운영팀 디스코드 웹훅 주소, 비우면 보내지 않음) |
| `AI_SERVER_URL` | 로컬은 없음, 운영은 `http://ai:8000` (디자인 분류 서버 주소, 연결되지 않으면 디자인 등록이 503으로 실패) |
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

아래 값이 서버의 `.env`에 없으면 `compose-prod.yaml` 검증 단계에서 배포가 중단됩니다. 기존 컨테이너는 계속 실행되므로, 값을 추가한 뒤 다시 배포합니다. 로컬에서는 `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`만 필수입니다. 나머지는 비워도 실행되지만, 관리자 로그인이 항상 실패하고 예약금 계좌는 빈 값으로 내려갑니다.

| 변수 | 설명 |
| --- | --- |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | 구글 로그인 OAuth 클라이언트 정보 |
| `GOOGLE_REDIRECT_URI` | `https://api.nailroad.site/auth/google/callback` (Google Cloud Console의 승인된 리디렉션 URI와 같아야 함) |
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

## AI 분류 서버 컨테이너

`compose-prod.yaml`의 `ai` 서비스는 `ai` 프로필이라 BE 배포는 이 컨테이너를 시작하거나 교체하지 않습니다. Nailroad/AI 레포의 CD가 `ai`만 교체하고, 검증된 이미지 주소를 서버 `.env`의 `AI_IMAGE`에 저장합니다. 값이 비어 있으면 AI 서버가 시작하지 않아 AI 배포가 실패하고, BE 배포에는 영향이 없습니다.

| 변수 | 설명 |
| --- | --- |
| `AI_DB_URL` | 분류 기준을 읽을 DB 주소. BE와 달리 `postgresql://호스트:5432/DB이름` 형식 |
| `AI_DB_USERNAME`, `AI_DB_PASSWORD` | 분류 기준(`filter_option`, `filter_rule`)을 읽을 DB 계정. 읽기 전용 계정 권장 |
| `OPENAI_API_KEY` | OpenAI API 키 |
| `VISION_MODEL`, `VISION_REASONING_EFFORT` | 선택. 기본값 `gpt-6-luna`, `medium` |
| `AI_MEM_LIMIT` | 선택. 기본값 `400m` |

`AWS_REGION`, `S3_BUCKET`은 BE와 같은 값을 씁니다. S3는 EC2 인스턴스 역할로 읽습니다.

## 모니터링

앱은 `/actuator/prometheus`에 지표를 공개하고, `compose-prod.yaml`의 `alloy` 서비스가 앱과 서버 지표를 1분마다 읽어 Grafana Cloud로 보냅니다. `alloy`는 `monitoring` 프로필이라 BE 배포는 이 컨테이너를 시작하거나 교체하지 않습니다.

| 변수 | 설명 |
| --- | --- |
| `METRICS_PASSWORD` | 지표 주소의 Basic 인증 비밀번호. 비어 있으면 아무도 지표를 볼 수 없음 |
| `GRAFANA_CLOUD_METRICS_URL` | Grafana Cloud의 Prometheus remote write 주소 |
| `GRAFANA_CLOUD_METRICS_USERNAME` | Grafana Cloud의 Prometheus 사용자 이름(숫자) |
| `GRAFANA_CLOUD_TOKEN` | 지표 쓰기 권한이 있는 Grafana Cloud 토큰 |
| `ALLOY_MEM_LIMIT` | 선택. 기본값 `256m` |

`monitoring/config.alloy`를 서버의 배포 폴더에 올린 뒤 실행합니다. 설정 파일은 CD가 보내지 않으므로, 바뀌면 다시 올리고 `alloy`를 재시작합니다.

```bash
docker compose -f compose-prod.yaml --profile monitoring up -d alloy
```

## 팀원

| [구동현](https://github.com/9dongs) | [Seoyoung Park](https://github.com/Mymyseoyoung) |
| :---: | :---: |
| <a href="https://github.com/9dongs"><img src="https://avatars.githubusercontent.com/u/144160177?v=4" width="120" alt="구동현 GitHub 프로필" /></a> | <a href="https://github.com/Mymyseoyoung"><img src="https://avatars.githubusercontent.com/u/162325695?v=4" width="120" alt="Seoyoung Park GitHub 프로필" /></a> |
| Backend Developer | Backend Developer |
| [@9dongs](https://github.com/9dongs) | [@Mymyseoyoung](https://github.com/Mymyseoyoung) |
