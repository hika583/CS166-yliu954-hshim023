-- Run after benchmark_data.sql in its fresh benchmark database.
-- No planner settings are changed and the same full queries run before/after.
\set ON_ERROR_STOP on
\pset pager off

DO $$
BEGIN
    IF to_regclass('assign_grade_ranking_idx') IS NOT NULL
       OR to_regclass('assign_student_result_idx') IS NOT NULL THEN
        RAISE EXCEPTION 'The new indexes already exist; use a fresh benchmark database';
    END IF;
END;
$$;

-- These are the SQL statements used by Java menu options 5 and 6.
PREPARE assignment_ranking (INTEGER, INTEGER, INTEGER, TEXT, INTEGER) AS
SELECT S.sid, S.name, A.grade
FROM assign A JOIN student S ON S.sid = A.sid
WHERE A.pid = $1 AND A.cid = $2 AND A.sectionnumber = $3
  AND A.term = $4 AND A.id = $5
ORDER BY A.grade DESC NULLS LAST, S.sid;

PREPARE unsubmitted_work (INTEGER) AS
SELECT AM.pid, AM.cid, AM.sectionnumber, AM.term, AM.id, AM.duedate
FROM enroll E
JOIN assignment AM USING (pid, cid, sectionnumber, term)
LEFT JOIN assign A ON A.pid = AM.pid AND A.cid = AM.cid
    AND A.sectionnumber = AM.sectionnumber AND A.term = AM.term
    AND A.id = AM.id AND A.sid = E.sid
WHERE E.sid = $1 AND A.turnindate IS NULL
ORDER BY AM.term, AM.cid, AM.sectionnumber, AM.pid, AM.id;

\echo 'BEFORE Q5 warmup'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE assignment_ranking(1, 1001, 1, '2026-Fall', 1);
\echo 'BEFORE Q6 warmup'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE unsubmitted_work(501);
\echo 'BEFORE Q5 measured 1'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE assignment_ranking(1, 1001, 1, '2026-Fall', 1);
\echo 'BEFORE Q6 measured 1'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE unsubmitted_work(501);
\echo 'BEFORE Q5 measured 2'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE assignment_ranking(1, 1001, 1, '2026-Fall', 1);
\echo 'BEFORE Q6 measured 2'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE unsubmitted_work(501);
\echo 'BEFORE Q5 measured 3'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE assignment_ranking(1, 1001, 1, '2026-Fall', 1);
\echo 'BEFORE Q6 measured 3'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE unsubmitted_work(501);

-- Re-prepare after index creation so both groups start with a fresh prepared
-- statement. Four executions per group stay below PostgreSQL's generic-plan
-- comparison threshold, without forcing a particular scan or join strategy.
DEALLOCATE assignment_ranking;
DEALLOCATE unsubmitted_work;
\ir create_indexes.sql
ANALYZE assign;

PREPARE assignment_ranking (INTEGER, INTEGER, INTEGER, TEXT, INTEGER) AS
SELECT S.sid, S.name, A.grade
FROM assign A JOIN student S ON S.sid = A.sid
WHERE A.pid = $1 AND A.cid = $2 AND A.sectionnumber = $3
  AND A.term = $4 AND A.id = $5
ORDER BY A.grade DESC NULLS LAST, S.sid;

PREPARE unsubmitted_work (INTEGER) AS
SELECT AM.pid, AM.cid, AM.sectionnumber, AM.term, AM.id, AM.duedate
FROM enroll E
JOIN assignment AM USING (pid, cid, sectionnumber, term)
LEFT JOIN assign A ON A.pid = AM.pid AND A.cid = AM.cid
    AND A.sectionnumber = AM.sectionnumber AND A.term = AM.term
    AND A.id = AM.id AND A.sid = E.sid
WHERE E.sid = $1 AND A.turnindate IS NULL
ORDER BY AM.term, AM.cid, AM.sectionnumber, AM.pid, AM.id;

\echo 'AFTER Q5 warmup'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE assignment_ranking(1, 1001, 1, '2026-Fall', 1);
\echo 'AFTER Q6 warmup'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE unsubmitted_work(501);
\echo 'AFTER Q5 measured 1'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE assignment_ranking(1, 1001, 1, '2026-Fall', 1);
\echo 'AFTER Q6 measured 1'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE unsubmitted_work(501);
\echo 'AFTER Q5 measured 2'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE assignment_ranking(1, 1001, 1, '2026-Fall', 1);
\echo 'AFTER Q6 measured 2'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE unsubmitted_work(501);
\echo 'AFTER Q5 measured 3'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE assignment_ranking(1, 1001, 1, '2026-Fall', 1);
\echo 'AFTER Q6 measured 3'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE unsubmitted_work(501);

SELECT indexname, pg_size_pretty(pg_relation_size(indexname::regclass)) AS size
FROM pg_indexes
WHERE schemaname = current_schema()
  AND indexname IN ('assign_grade_ranking_idx', 'assign_student_result_idx')
ORDER BY indexname;
