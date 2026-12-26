-- 관리자 AI 분류 검수(#188)에 쓰는 검수 완료 시각과 AI 원래 분류 결과 컬럼을 추가한다. #188 배포 전에 실행한다.
-- 검수 완료 시각이 없으면 검수 대기라서 기존 디자인은 모두 검수 대기가 된다. 여러 번 실행해도 안전하다.
ALTER TABLE design ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMP;
ALTER TABLE design ADD COLUMN IF NOT EXISTS ai_filters VARCHAR(255)[];
