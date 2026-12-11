# CS166 Grade Database

Java Swing/JDBC grade database. The GUI is adapted from the instructor-provided
`IMDbExplorer.java` starter. The Lab 6 terminal menu is also available.

## Requirements

- JDK 8 or newer (`java` and `javac` on PATH, or set `JAVA_HOME`).
- PostgreSQL. The local tests used PostgreSQL 17.11 and JDK 17.
- The JDBC driver is included in `interface/lib`; no Maven setup is needed.

On a Mac with a registered JDK 17 installation, use:

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"
```

## Run locally

From the project folder, with PostgreSQL running:

```sh
createdb "${USER}_project_DB"
psql -X -v ON_ERROR_STOP=1 -d "${USER}_project_DB" -f sql/load.sql
psql -X -v ON_ERROR_STOP=1 -d "${USER}_project_DB" -f sql/create_indexes.sql
PGPORT=5432 ./interface/compile.sh --setup
PGPORT=5432 ./interface/compile.sh --gui
```

Use an empty database. `load.sql` creates the schema and sample records; it does
not reset existing tables. The index script can be run again safely.

The application uses `PGHOST` (default `localhost`), `PGPORT` (default `31280`
for the lab), `DB_NAME` (default `${USER}_project_DB`), `DB_USER` (default
`${USER}`), and `PGPASSWORD` if required. `JDBC_JAR` can select another driver.
Do not put passwords in source files.

`--setup` first creates the staff application login using the database owner's
connection. Enter a username and a password of at least eight characters in
the terminal; passwords are not echoed or stored as plaintext. There are no
default passwords. Run it again while signed in as staff to create a student
login linked to an existing student ID, such as 101.

If you already loaded the earlier Phase 2 database, apply the additions once
with `psql -X -v ON_ERROR_STOP=1 -d "${USER}_project_DB" -f sql/phase2_features.sql`.
This preserves the existing records. New databases get it through `load.sql`.

For an unpacked JDK, set `JAVA_HOME` directly to its folder containing `bin/java`
and `bin/javac` (on macOS, the archive's `Contents/Home`). The GUI needs a desktop
session. Use `./interface/compile.sh` without arguments for the terminal menu.
The terminal menu also requires a staff application login in an interactive
terminal, where password input is hidden.

## Code layout

- `interface/GradeExplorer.java`: Swing screens and form handling.
- `interface/GradeDatabase.java`: shared CRUD, reports, validation, access rules,
  and transactions.
- `interface/EmbeddedSQL.java`: terminal prompts and printed results using the
  same database class; relationship searches use fixed SQL with bound values.
- `interface/AccountSetup.java`: initial staff and student account setup.
- `tests/java/`: automated checks, separate from the application code.

## Using the GUI

- Sign in with the staff or student application account. Staff have the Records
  and Reports tabs. Students have My courses and their allowed reports only.
- **Records:** choose a table and search, or leave search blank to list all rows.
  Use **New / clear**, fill the fields, then **Add record**.
- Select a row to edit its non-key fields and **Save changes**. The selected
  record stays correct after sorting. Key fields are fixed while editing.
- **Delete record** asks for confirmation. Foreign keys can block deletion.
  Memberships and enrollments have only key fields; delete and re-add them to
  change their keys.
- **Reports:** select one of the six reports, enter its requested IDs/term,
  and click **Run report**. Results are read-only. Unknown grades/dates are
  displayed as `(unknown)`; a grade of zero stays zero.

Queries run in a background worker. Controls are disabled while a request is
running, and errors keep the entered form values so they can be corrected.

Staff can select a student and choose **Create student login**. A student login
can see its own enrollments, current/final grades, remaining units, missing
submissions, and aggregate assignment averages for enrolled sections. It cannot
browse/edit records, choose another student's ID, or view named class rankings.
Signing out clears the previous results and forms.

The application enforces these permissions in the JDBC service as well as the
GUI. Both interfaces require staff authentication for record editing. Keep the
PostgreSQL owner credentials with staff; direct SQL is a trusted staff tool. This is
application access control, not PostgreSQL row-level security.

## Finalizing assignment weights

In Records, select **Sections**, choose the section, then **Finalize weights**.
The section needs at least one assignment and weights totaling exactly 100.
Once finalized, assignment changes are blocked until staff choose **Reopen
weights**. Database triggers enforce the same rule for direct SQL and serialize
concurrent edits/finalization. Grades can still be entered. The existing grade
view calculates a final grade only when total and graded weights are both 100.

## Run on the CS166 server

In the course Bash shell:

```sh
cd output/CS166_Phase1
source startPostgreSQL.sh
source createPostgreDB.sh
cd ../../interface
./compile.sh --setup
./compile.sh
```

The creation helper loads the canonical schema, sample data, and Phase 2
indexes. Do not run `load.sql` a second time. It stops on errors and does not
reset a retained database. Set `PGPORT` if your assigned lab port differs from
31280. When finished, use the lab's `stopPostgreDB.sh` helper.

The lab helper commands require the course environment; local validation used
standard PostgreSQL commands. In a desktop session, use `./compile.sh --gui`.
The terminal command above also works in a text-only SSH session.

## Menus and reports

The main menu keeps options 0-10: insert, reports 1-6, update, delete, search,
and exit. A blank grade or date means unknown. Zero is a recorded grade.
Reports 1, 2, and 5 ask for professor ID, course ID, section number, and term,
then assignment ID or student ID. IDs distinguish people with the same name.

1. Average grade for one assignment in one section/term.
2. A student's current weighted course grade.
3. Remaining units: the student’s requirement minus the units of every enrolled
   offering, including repeated terms and ungraded courses, with a minimum of zero.
4. Students enrolled in every course offered by their department.
5. Assignment results ordered by grade, with ungraded results last.
6. Assignments without a recorded submission, including missing result rows.

User values are bound with `PreparedStatement`. Invalid input, duplicates,
missing parents, blocked deletes, and connection failures are reported without
executing input as SQL. Assignment/enrollment result creation is transactional.

## Tests

Testing and packaging scripts use Python 3.7 or newer; no Python packages are required.

```sh
python3 scripts/test_phase2.py
# Include the Swing workflow checks from a desktop session:
python3 scripts/test_phase2.py --gui
```

This starts its own temporary PostgreSQL server and database, loads the sample
data, runs the 42 database checks and Java integration tests, then stops and
removes the test server. It does not use the application database. PostgreSQL
server tools must be on PATH; run as a normal OS user, not root.

See [testing notes](docs/phase2-testing.md). Logs are written to
`tmp/phase2-tests/`. Build files stay in `interface/build/`.

## Indexing

See [indexing results](docs/phase2-indexing.md) for the two indexes, actual
before/after plans and timings, and the commands to repeat the benchmark in a
new database. Benchmark data is separate from application sample data.

## Report

The combined [Phase 2 report](docs/phase2-report.md) covers the current terminal
and GUI application, schema, query examples, testing evidence, and indexing results.
It includes the teammate's original ER diagram. The
[editable Google Doc](https://docs.google.com/document/d/13GHk1SgnthkwQErpTEYQq0RMwA1KPODFfrL5UCJ0jic/edit)
and [PDF copy](output/pdf/CS166_Phase2_Report.pdf) have the formatted version.

The [15-minute demo guide](docs/phase2-demo.md) includes both presenters, exact
sample inputs/results, student access, finalization, and cleanup. School-server
validation requires a working school SSH login; see the testing notes for its
current status.

## Submission ZIP

After committing the final files, run `python3 scripts/prepare_phase2_submission.py`.
It creates `output/CS166_Phase2_Final.zip` with source, SQL/data, driver, report,
the teammate's original diagram, testing evidence, and demo instructions.

## Phase 1

The Phase 1 schema/data are preserved in `sql/`, and the teammate's diagram is
`output/CS166_Phase1/ER_Diagram.pdf`. The combined report documents that design
and the Phase 2 account/finalization support tables.
