# Phase 2 testing

Tested locally on November 30, 2026 with PostgreSQL 17.11, JDK 17, and the
bundled JDBC 42.7.15 driver. Java is compiled for Java 8 compatibility.

Run `python3 scripts/test_phase2.py` from the project folder. It creates its own
temporary database and removes it after testing. The Java test program refuses
to run without the test-database flag and checks the supplied seed counts
before changing records.

## Results

- Schema and sample data loaded successfully.
- All 42 existing database checks passed.
- All 59 Java integration checks passed.
- The index script succeeded when applied twice.
- The compiled main menu handled an invalid choice and closed input.
- A missing database produced a readable error and a nonzero exit status.

The Java checks call the actual insert, update, delete, search, and report
methods with simulated keyboard input, then check PostgreSQL records or printed
results. They cover all six reports, all insert choices, all update choices,
all nine delete paths, and every search submenu.

Specific cases include `O'Connor`, SQL-looking text stored literally, numeric
SQL injection rejected as invalid input, blank fields, malformed numbers/dates,
duplicate keys, missing parents, out-of-range grades/weights/units, NULL and zero
grades, repeated sections in different terms, and a grade for a missing result
row with a valid enrollment/assignment.

Two tests use a temporary trigger to reject result creation halfway through
an operation. Both the new assignment/enrollment and their result rows roll
back. The trigger and test records are removed, and all nine seed-table counts
are checked again after the run.

The sample report checks include assignment average 60%, current grade 86%,
remaining units 180 for student 106, grade ordering 102/101/103, and three
missing submissions for student 106. Assignment IDs are scoped to their section
and term instead of being averaged across unrelated offerings.

## Evidence

[Java test output](phase2-java-test-results.txt) and
[database check output](phase2-database-test-results.txt) contain the actual
successful run. Full load, console, EOF, and connection-error logs are generated
under `tmp/phase2-tests/` when the command is run.

The course-server helpers were not executed locally. No GUI or hosted-server
test is claimed by these results.
