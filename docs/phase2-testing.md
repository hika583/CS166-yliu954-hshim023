# Phase 2 testing

Tested locally on December 11, 2026 with PostgreSQL 17.11, JDK 17, and the
bundled JDBC 42.7.15 driver. Java is compiled for Java 8 compatibility.

Run `python3 scripts/test_phase2.py --gui` from a desktop session in the project
folder. Omit `--gui` for the terminal/database checks only. It creates its own
temporary database and removes it after testing. The Java test program refuses
to run without the test-database flag and checks the supplied seed counts
before changing records.

## Results

- Schema and sample data loaded successfully.
- All 42 existing database checks passed.
- All 59 Java integration checks passed.
- All 49 Swing GUI integration checks passed.
- All 26 access/finalization checks passed, including concurrent database edits.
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
remaining units 164 for student 101 and 176 for student 106, grade ordering 102/101/103, and three
missing submissions for student 106. Assignment IDs are scoped to their section
and term instead of being averaged across unrelated offerings.

Remaining-units checks cover all six seed students, repeated offerings, ungraded
enrollments, no enrollments, a zero minimum, and recalculation after deletion.

## Evidence

Java regression sources are under `tests/java`, separate from the four runtime
Java files in `interface`. Both interfaces share the database class. Terminal
entrypoint checks use a real pseudo-terminal to test staff login, hidden password
input, menu validation, and EOF.

The GUI checks use the real visible application: they select tables/reports,
fill the forms, click buttons, and handle the actual dialogs on Swing's event
thread. Independent JDBC queries check saved records. They cover all nine
tables, all six reports, insert/update/delete paths, read-only tables, NULL/zero
grades, malformed input, duplicate keys, foreign keys, and sorted composite-key
selection across two terms.

Additional checks hold a database table lock while confirming the event thread
stays responsive and buttons are disabled; close/reopen the GUI and verify the
saved values; then terminate only the GUI connection in the disposable database
and verify that a failed table switch cannot show the previous table's rows.

[Records capture](screenshots/phase2-records.png) and
[report capture](screenshots/phase2-reports.png) are rendered from the client
area of the running application. They do not capture other desktop content.
The [student capture](screenshots/phase2-student.png) shows the restricted view.

The access checks cover wrong passwords, salted hashes, staff-only mutations,
student ID spoofing, enrollment-limited averages, and hidden peer identities.
They reject empty/under/over-100 schemes, finalize exactly 100, verify direct
SQL cannot edit a finalized assignment, and reopen the scheme. Two tests use
independent connections and real row locks to check both orders of a concurrent
weight edit and finalization. A real terminal account-setup check confirmed that
passwords are not echoed and non-terminal password input is rejected.

[Java test output](phase2-java-test-results.txt) and
[database check output](phase2-database-test-results.txt) contain the actual
successful run. [GUI test output](phase2-gui-test-results.txt) records all 49 GUI
checks; [access test output](phase2-access-test-results.txt) records the 26 access
and finalization checks. Full load, console, EOF, and connection-error logs are generated
under `tmp/phase2-tests/` when the command is run.

The GUI ran on macOS with a standalone Temurin JDK 17. The course-server helpers
were not executed locally. Hosted-server and Java 8 runtime tests are not claimed.

## School server and demo

Both school SSH aliases responded but rejected the available authentication;
no remote files or databases were changed. [Server-check notes](phase2-server-check.txt)
record that blocker. The school run is still pending interactive sign-in.
The [demo guide](phase2-demo.md) is prepared; the two-person presentation has not
been rehearsed or delivered by these automated tests.
