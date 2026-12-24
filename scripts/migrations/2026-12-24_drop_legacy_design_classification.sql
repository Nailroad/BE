-- 디자인 분류를 design_filter로 옮기면서 쓰지 않게 된 옛 분류 컬럼과 tag 테이블을 지운다.
-- ddl-auto는 컬럼·테이블을 지우지 않으므로 기존 DB에 수동으로 적용한다. 여러 번 실행해도 안전하다.
-- 이전 버전 서버가 이 컬럼을 읽으므로, 이 변경이 배포된 뒤에 실행한다. 운영에는 옮길 데이터가 없다.
ALTER TABLE design
    DROP COLUMN IF EXISTS category_code,
    DROP COLUMN IF EXISTS shape_code,
    DROP COLUMN IF EXISTS color_code;

DROP TABLE IF EXISTS tag;
