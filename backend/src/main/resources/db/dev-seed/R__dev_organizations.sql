-- 開発用のサンプルの組織。画面から融資案件を作るときに使う。
INSERT INTO organization (name, kind) VALUES
    ('サンプル商事', 'BORROWER'),
    ('リード銀行', 'FINANCIAL_INSTITUTION'),
    ('出資銀行A', 'FINANCIAL_INSTITUTION'),
    ('出資銀行B', 'FINANCIAL_INSTITUTION')
ON CONFLICT (name) DO NOTHING;
