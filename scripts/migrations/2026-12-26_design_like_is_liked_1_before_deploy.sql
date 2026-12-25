-- 디자인 좋아요를 "행이 있으면 좋아요한 상태"로 바꾸기 위한 1단계. #49 배포 전에 실행한다.
-- 1) 새 서버는 is_liked를 저장하지 않으므로 기본값을 TRUE로 둔다. 배포 직후 저장한 좋아요가 2단계에서 지워지지 않는다.
-- 2) 새 서버는 행만 보고 좋아요로 판단하므로, 좋아요를 취소한 기록(is_liked가 TRUE가 아닌 행)을 배포 전에 지운다.
-- 이전 서버는 is_liked가 FALSE인 행을 좋아요로 보지 않으므로, 먼저 지워도 화면이 달라지지 않는다.
-- ddl-auto는 기본값을 바꾸지 않으므로 기존 DB에 수동으로 적용한다. 여러 번 실행해도 안전하다.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = current_schema() AND table_name = 'design_like' AND column_name = 'is_liked') THEN
        ALTER TABLE design_like ALTER COLUMN is_liked SET DEFAULT TRUE;
        DELETE FROM design_like WHERE is_liked IS NOT TRUE;
    END IF;
END $$;
