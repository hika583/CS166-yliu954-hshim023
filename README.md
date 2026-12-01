# CS166 Grade Database

Java/JDBC terminal application using the Lab 6 menu workflow. The GUI is still
a separate Phase 2 task.

## Requirements

- JDK 8 or newer (`java` and `javac` on PATH, or set `JAVA_HOME`).
- PostgreSQL. The local tests used PostgreSQL 17.11 and JDK 17.
- The JDBC driver is included in `interface/lib`; no Maven setup is needed.

On a Mac with Homebrew's JDK 17, use:

```sh
export JAVA_HOME="$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home"
```

## Run locally

From the project folder, with PostgreSQL running:

```sh
createdb "${USER}_project_DB"
psql -X -v ON_ERROR_STOP=1 -d "${USER}_project_DB" -f sql/load.sql
psql -X -v ON_ERROR_STOP=1 -d "${USER}_project_DB" -f sql/create_indexes.sql
PGPORT=5432 ./interface/compile.sh
```

Use an empty database. `load.sql` creates the schema and sample records; it does
not reset existing tables. The index script can be run again safely.

The application uses `PGHOST` (default `localhost`), `PGPORT` (default `31280`
for the lab), `DB_NAME` (default `${USER}_project_DB`), `DB_USER` (default
`${USER}`), and `PGPASSWORD` if required. `JDBC_JAR` can select another driver.
Do not put passwords in source files.

## Run on the CS166 server

In the course Bash shell:

```sh
cd output/CS166_Phase1
source startPostgreSQL.sh
source createPostgreDB.sh
cd ../../interface
./compile.sh
```

The creation helper loads the canonical schema, sample data, and Phase 2
indexes. Do not run `load.sql` a second time. It stops on errors and does not
reset a retained database. Set `PGPORT` if your assigned lab port differs from
31280. When finished, use the lab's `stopPostgreDB.sh` helper.

The lab helper commands require the course environment; local validation used
standard PostgreSQL commands.

## Menus and reports

The main menu keeps options 0-10: insert, reports 1-6, update, delete, search,
and exit. A blank grade or date means unknown. Zero is a recorded grade.
Reports 1, 2, and 5 ask for professor ID, course ID, section number, and term,
then assignment ID or student ID. IDs distinguish people with the same name.

1. Average grade for one assignment in one section/term.
2. A student's current weighted course grade.
3. Remaining units, counting each completed passing course once (final grade
   at least 60); incomplete enrollments do not earn units.
4. Students enrolled in every course offered by their department.
5. Assignment results ordered by grade, with ungraded results last.
6. Assignments without a recorded submission, including missing result rows.

User values are bound with `PreparedStatement`. Invalid input, duplicates,
missing parents, blocked deletes, and connection failures are reported without
executing input as SQL. Assignment/enrollment result creation is transactional.

## Tests

```sh
python3 scripts/test_phase2.py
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
application, schema, query examples, testing evidence, and indexing results.
It includes the teammate's original ER diagram. The
[editable Google Doc](https://docs.google.com/document/d/13GHk1SgnthkwQErpTEYQq0RMwA1KPODFfrL5UCJ0jic/edit)
and [PDF copy](output/pdf/CS166_Phase2_Report.pdf) have the formatted version.
GUI work remains unfinished.

## Phase 1

The original report, SQL, data, and teammate diagram remain under `output/` and
`docs/`. The Phase 2 run commands above use the canonical `sql/` files.
