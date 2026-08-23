-- Cache of the generated personal-file report PDF per employee per language.
--
-- Deliberately latest-only, not an append-only history: "Export Report" serves
-- whatever is cached here until the user explicitly regenerates, at which point
-- this row is overwritten. See PersonalFileReportService.
CREATE TABLE IF NOT EXISTS emp_personal_file_report (
    id              BIGSERIAL PRIMARY KEY,
    emp_no          VARCHAR(20) NOT NULL REFERENCES emp_master(emp_no),
    lang            VARCHAR(5)  NOT NULL,
    storage_key     VARCHAR(500) NOT NULL,
    generated_at    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    generated_by    VARCHAR(20),
    CONSTRAINT uq_emp_personal_file_report_emp_lang UNIQUE (emp_no, lang),
    CONSTRAINT ck_emp_personal_file_report_lang CHECK (lang IN ('ta', 'hi'))
);

COMMENT ON TABLE emp_personal_file_report IS
    'Latest cached personal-file report PDF per (employee, language). Overwritten on regenerate, not versioned.';
