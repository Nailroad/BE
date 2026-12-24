-- 디자인 좋아요는 행이 있으면 좋아요한 상태로 보므로 is_liked 컬럼을 지운다. (샵 찜과 같은 방식)
-- ddl-auto는 컬럼을 지우지 않으므로 기존 DB에 수동으로 적용한다. 여러 번 실행해도 안전하다.
-- 이 변경이 배포된 뒤에 실행한다. 좋아요를 취소한 기록(is_liked가 TRUE가 아닌 행)은 먼저 지운다.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = current_schema() AND table_name = 'design_like' AND column_name = 'is_liked') THEN
        DELETE FROM design_like WHERE is_liked IS NOT TRUE;
        ALTER TABLE design_like DROP COLUMN is_liked;
    END IF;
END $$;
