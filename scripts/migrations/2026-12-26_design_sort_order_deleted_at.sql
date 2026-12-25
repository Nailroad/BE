-- 사장님 디자인 관리(#171)에 쓰는 노출 순서와 삭제 시각 컬럼을 추가한다. #171 배포 전에 실행한다.
-- 기존 디자인은 순서가 모두 0이고, 순서가 같으면 등록한 순서대로 보여주므로 값을 따로 채우지 않는다.
-- 이전 서버가 sort_order 없이 저장해도 기본값이 들어가므로 먼저 실행해도 된다. 여러 번 실행해도 안전하다.
ALTER TABLE design ADD COLUMN IF NOT EXISTS sort_order INTEGER NOT NULL DEFAULT 0;
ALTER TABLE design ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP;
