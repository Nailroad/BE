-- 관리자 디자인 숨김(#185)에 쓰는 공개 여부 컬럼을 추가한다. #185 배포 전에 실행한다.
-- 기존 디자인은 모두 공개로 둔다. 이전 서버가 visible 없이 저장해도 기본값이 들어가므로 먼저 실행해도 된다. 여러 번 실행해도 안전하다.
ALTER TABLE design ADD COLUMN IF NOT EXISTS visible BOOLEAN NOT NULL DEFAULT TRUE;
