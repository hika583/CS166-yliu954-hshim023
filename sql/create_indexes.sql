-- Optional Phase 2 indexes for the two reports below. Safe to apply twice.
\set ON_ERROR_STOP on

CREATE INDEX IF NOT EXISTS assign_grade_ranking_idx
    ON assign (pid, cid, sectionnumber, term, id, grade DESC NULLS LAST, sid);

CREATE INDEX IF NOT EXISTS assign_student_result_idx
    ON assign (sid, pid, cid, sectionnumber, term, id, turnindate);
