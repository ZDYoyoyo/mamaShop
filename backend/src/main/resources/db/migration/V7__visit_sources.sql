-- 後台「來源統計」：每天各來源有幾次造訪（2027-01-01）。
-- 只存「日期＋來源名稱＋次數」，不存 IP、完整網址或任何能辨識個人的資料。
CREATE TABLE visit_sources (
    id          BIGSERIAL    PRIMARY KEY,
    visit_date  DATE         NOT NULL,              -- 台灣日期
    source      VARCHAR(30)  NOT NULL,              -- 例如 facebook、instagram、threads、direct、或連結標記 ?from= 的值
    visits      INTEGER      NOT NULL DEFAULT 0,

    CONSTRAINT uk_visit_sources_date_source UNIQUE (visit_date, source),
    CONSTRAINT ck_visit_sources_visits CHECK (visits >= 0)
);
