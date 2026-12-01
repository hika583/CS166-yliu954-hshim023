-- Run only in a NEW EMPTY benchmark database, not the application database.
-- Example: createdb cs166_benchmark
--          psql -X -v ON_ERROR_STOP=1 -d cs166_benchmark -f sql/benchmark_data.sql
\set ON_ERROR_STOP on

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname NOT LIKE 'pg_%' AND n.nspname <> 'information_schema'
          AND c.relkind IN ('r', 'p', 'v', 'm')
    ) THEN
        RAISE EXCEPTION 'Use a new empty database for benchmark_data.sql';
    END IF;
END;
$$;

\ir create_tables.sql

BEGIN;
INSERT INTO professor VALUES (1, 'Benchmark Professor');
INSERT INTO department VALUES (10, 'Benchmark Department', 1);
INSERT INTO worksin VALUES (1, 10);

INSERT INTO student
SELECT sid, 'Benchmark Student ' || sid, 10, 180
FROM generate_series(1, 1000) AS s(sid);

INSERT INTO course
SELECT cid, cid, 4 FROM generate_series(1001, 1010) AS c(cid);

INSERT INTO teach
SELECT 1, cid, 1, '2026-Fall', 10 FROM course;

INSERT INTO assignment
SELECT 1, c.cid, 1, '2026-Fall', a.id, 5, DATE '2026-12-01' + a.id
FROM course c CROSS JOIN generate_series(1, 20) AS a(id);

INSERT INTO enroll
SELECT 1, c.cid, 1, '2026-Fall', s.sid
FROM course c CROSS JOIN student s;

-- About 198,000 results. Deterministic gaps, NULL submissions, submitted but
-- ungraded work, and decimal grades keep the missing-work query meaningful.
INSERT INTO assign
SELECT 1, a.cid, 1, '2026-Fall', a.id, s.sid,
       CASE WHEN (s.sid + a.cid + a.id) % 13 = 0
                  OR (s.sid + a.cid + a.id) % 17 = 0 THEN NULL
            ELSE ((s.sid * 37 + a.cid * 11 + a.id * 17) % 10001)::NUMERIC / 100 END,
       CASE WHEN (s.sid + a.cid + a.id) % 13 = 0 THEN NULL
            ELSE DATE '2026-11-01' + (a.id % 20) END
FROM assignment a CROSS JOIN student s
WHERE (s.sid + a.cid + a.id) % 101 <> 0;
COMMIT;

VACUUM (ANALYZE);

SELECT 'student' AS table_name, COUNT(*) AS rows FROM student
UNION ALL SELECT 'teach', COUNT(*) FROM teach
UNION ALL SELECT 'assignment', COUNT(*) FROM assignment
UNION ALL SELECT 'enroll', COUNT(*) FROM enroll
UNION ALL SELECT 'assign', COUNT(*) FROM assign;
