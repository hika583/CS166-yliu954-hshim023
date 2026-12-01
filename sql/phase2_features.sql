-- Phase 2 additions, loaded by load.sql. Safe to apply again to an existing schema.
BEGIN;

CREATE TABLE IF NOT EXISTS app_account (
    username TEXT PRIMARY KEY CHECK (username ~ '^[a-z0-9._-]{3,64}$'),
    salt BYTEA NOT NULL CHECK (octet_length(salt) = 16),
    password_hash BYTEA NOT NULL CHECK (octet_length(password_hash) = 32),
    iterations INTEGER NOT NULL CHECK (iterations >= 120000),
    role TEXT NOT NULL CHECK (role IN ('staff', 'student')),
    sid INTEGER UNIQUE REFERENCES student(sid),
    CHECK ((role = 'staff' AND sid IS NULL) OR (role = 'student' AND sid IS NOT NULL))
);

CREATE TABLE IF NOT EXISTS grading_scheme (
    pid INTEGER NOT NULL,
    cid INTEGER NOT NULL,
    sectionnumber INTEGER NOT NULL,
    term TEXT NOT NULL,
    finalized_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (pid, cid, sectionnumber, term),
    FOREIGN KEY (pid, cid, sectionnumber, term)
        REFERENCES teach(pid, cid, sectionnumber, term)
);

-- Both paths lock the section first, so finalizing cannot race a weight edit.
CREATE OR REPLACE FUNCTION check_grading_scheme() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    assignment_count BIGINT;
    total_weight NUMERIC;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        PERFORM 1 FROM teach T
        WHERE (T.pid, T.cid, T.sectionnumber, T.term) IN
            ((OLD.pid, OLD.cid, OLD.sectionnumber, OLD.term),
             (NEW.pid, NEW.cid, NEW.sectionnumber, NEW.term))
        ORDER BY T.pid, T.cid, T.sectionnumber, T.term FOR UPDATE;
    ELSIF TG_OP = 'DELETE' THEN
        PERFORM 1 FROM teach T WHERE (T.pid, T.cid, T.sectionnumber, T.term) =
            (OLD.pid, OLD.cid, OLD.sectionnumber, OLD.term) FOR UPDATE;
        RETURN OLD;
    ELSE
        PERFORM 1 FROM teach T WHERE (T.pid, T.cid, T.sectionnumber, T.term) =
            (NEW.pid, NEW.cid, NEW.sectionnumber, NEW.term) FOR UPDATE;
    END IF;

    SELECT COUNT(*), COALESCE(SUM(weight), 0) INTO assignment_count, total_weight
    FROM assignment WHERE (pid, cid, sectionnumber, term) =
        (NEW.pid, NEW.cid, NEW.sectionnumber, NEW.term);
    IF assignment_count = 0 OR total_weight <> 100 THEN
        RAISE EXCEPTION 'A finalized scheme needs assignments totaling exactly 100.' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION check_assignment_scheme() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    frozen BOOLEAN := false;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        PERFORM 1 FROM teach T
        WHERE (T.pid, T.cid, T.sectionnumber, T.term) IN
            ((OLD.pid, OLD.cid, OLD.sectionnumber, OLD.term),
             (NEW.pid, NEW.cid, NEW.sectionnumber, NEW.term))
        ORDER BY T.pid, T.cid, T.sectionnumber, T.term FOR UPDATE;
    ELSIF TG_OP = 'DELETE' THEN
        PERFORM 1 FROM teach T WHERE (T.pid, T.cid, T.sectionnumber, T.term) =
            (OLD.pid, OLD.cid, OLD.sectionnumber, OLD.term) FOR UPDATE;
    ELSE
        PERFORM 1 FROM teach T WHERE (T.pid, T.cid, T.sectionnumber, T.term) =
            (NEW.pid, NEW.cid, NEW.sectionnumber, NEW.term) FOR UPDATE;
    END IF;

    IF TG_OP <> 'INSERT' THEN
        SELECT EXISTS (SELECT 1 FROM grading_scheme WHERE (pid, cid, sectionnumber, term) =
            (OLD.pid, OLD.cid, OLD.sectionnumber, OLD.term)) INTO frozen;
    END IF;
    IF TG_OP <> 'DELETE' THEN
        frozen := frozen OR EXISTS (SELECT 1 FROM grading_scheme WHERE (pid, cid, sectionnumber, term) =
            (NEW.pid, NEW.cid, NEW.sectionnumber, NEW.term));
    END IF;
    IF frozen THEN
        RAISE EXCEPTION 'Reopen the finalized grading scheme before editing assignments.' USING ERRCODE = '55000';
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION check_assignment_truncate() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM grading_scheme) THEN
        RAISE EXCEPTION 'Reopen finalized grading schemes before clearing assignments.' USING ERRCODE = '55000';
    END IF;
    RETURN NULL;
END;
$$;

DROP TRIGGER IF EXISTS grading_scheme_check ON grading_scheme;
CREATE TRIGGER grading_scheme_check BEFORE INSERT OR UPDATE OR DELETE ON grading_scheme
    FOR EACH ROW EXECUTE FUNCTION check_grading_scheme();

DROP TRIGGER IF EXISTS assignment_scheme_check ON assignment;
CREATE TRIGGER assignment_scheme_check BEFORE INSERT OR UPDATE OR DELETE ON assignment
    FOR EACH ROW EXECUTE FUNCTION check_assignment_scheme();

DROP TRIGGER IF EXISTS assignment_truncate_check ON assignment;
CREATE TRIGGER assignment_truncate_check BEFORE TRUNCATE ON assignment
    FOR EACH STATEMENT EXECUTE FUNCTION check_assignment_truncate();

COMMIT;
