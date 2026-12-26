-- v1.0.0에서 쓰지 않게 된 옛 디자인 분류, 디자인 좋아요 여부, 취향 스타일 컬럼과 테이블을 지운다.
-- ddl-auto는 컬럼과 테이블을 지우지 않으므로 기존 DB에 수동으로 적용한다. 여러 번 실행해도 안전하다.
-- 이전 버전 서버가 읽으므로 v1.0.0이 배포된 뒤에 실행한다.
ALTER TABLE design
    DROP COLUMN IF EXISTS category_code,
    DROP COLUMN IF EXISTS shape_code,
    DROP COLUMN IF EXISTS color_code;
ALTER TABLE design_like DROP COLUMN IF EXISTS is_liked;
ALTER TABLE "user" DROP COLUMN IF EXISTS preferred_style_codes;
DROP TABLE IF EXISTS tag;
DROP TABLE IF EXISTS preferred_style;
