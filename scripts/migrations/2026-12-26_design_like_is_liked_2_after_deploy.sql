-- 디자인 좋아요 is_liked 정리 2단계. #49가 배포된 뒤에 실행한다. (1단계: 2026-12-26_design_like_is_liked_1_before_deploy.sql)
-- 이전 서버가 이 컬럼을 읽으므로 배포 후에 지운다. 배포 뒤 저장한 행은 기본값 TRUE로 들어가 있어 지울 행이 없다.
-- ddl-auto는 컬럼을 지우지 않으므로 기존 DB에 수동으로 적용한다. 여러 번 실행해도 안전하다.
ALTER TABLE design_like DROP COLUMN IF EXISTS is_liked;
