[Editable Google Doc](https://docs.google.com/document/d/13GHk1SgnthkwQErpTEYQq0RMwA1KPODFfrL5UCJ0jic/edit)

# CS166 Phase 2 Report

Grade Database
Yilin Liu and Hikaru Shimada
November 30, 2026

## 1. Overview

This project keeps courses, sections, assignments, enrollments, and grades in one PostgreSQL database. Professors can record results and check class performance. Students can check their grades and remaining graduation units.

The Java application now includes a Swing GUI adapted from the instructor-provided IMDbExplorer.java starter. Records supports insert, search, update, and delete across all nine tables. Reports runs the six project queries. The Lab 6 terminal menu is also available.

### Implementation

GradeExplorer.java builds the Swing forms, tables, and dialogs. GradeDatabase.java handles typed validation and prepared JDBC statements for the GUI. EmbeddedSQL.java keeps the terminal menu. PostgreSQL stores the records, and enrollment_grades calculates current/final grades. compile.sh builds and launches either interface without Maven.

All user values are bound through PreparedStatement. IDs, numbers, dates, and required fields are checked before execution. Duplicate keys, missing parents, blocked deletes, and connection failures return readable errors. A blank optional grade/date becomes NULL; zero stays a recorded grade.

Department creation and deletion use transactions. Adding an assignment or enrollment also creates its result rows in the same transaction, so a child failure rolls back the whole operation. These operations lock the section row when needed.

### Team contributions

Yilin Liu created the ER diagram and the initial terminal CRUD, search, and six reports in [PR #2](https://github.com/hika583/CS166-yliu954-hshim023/pull/2). Hikaru Shimada handled the Phase 1 database files and the Phase 2 input-safety fixes, error handling, integration testing, indexing analysis, GUI adaptation, access/finalization rules, and documentation in [PR #3](https://github.com/hika583/CS166-yliu954-hshim023/pull/3).

## 2. Relational design

The nine Phase 1 relations are unchanged. Phase 2 adds the two support tables in Section 6 for accounts and grading-scheme state. K means (pid, cid, sectionnumber, term). Assignment IDs are local to a section and term. PK means primary key; FK means foreign key.

| Relation and attributes | Primary key / dependency | Foreign keys |
| --- | --- | --- |
| professor(pid, name) | pid -> name | None |
| course(cid, coursenumber, unit) | cid -> coursenumber, unit | None |
| department(did, name, manageby) | did -> name, manageby; name is an alternate key | (manageby, did) -> worksin |
| student(sid, name, dept, unitrequirement) | sid -> name, dept, unitrequirement | dept -> department |
| worksin(pid, did) | (pid, did); no non-key attributes | pid -> professor; did -> department |
| teach(K, dept) | K -> dept | cid -> course; dept -> department; (pid, dept) -> worksin |
| assignment(K, id, weight, duedate) | (K, id) -> weight, duedate | K -> teach |
| enroll(K, sid) | (K, sid); no non-key attributes | K -> teach; sid -> student |
| assign(K, id, sid, grade, turnindate) | (K, id, sid) -> grade, turnindate | (K, id) -> assignment; (K, sid) -> enroll |

The primary key in each row determines its non-key attributes. Department also has the dependency name -> did, manageby because its name is unique. WorksIn and Enroll contain only key attributes. Under these dependencies, the relations satisfy 3NF: names, assignment details, and individual results are stored separately, and totals are calculated.

### Integrity constraints

- IDs and section numbers are positive. Names and terms cannot be blank. Course units are 1-12; student requirements are 1-300.

- Grades are 0-100. Weights are greater than zero and at most 100. Both use decimal percentages. Due dates, submission dates, and grades can be unknown.

- A result must reference both an assignment and an enrollment in the same section. Referenced parent records cannot be deleted.

- The department manager must belong to that department. This FK is deferred until commit so the department and manager membership can be created together.

## 3. ER diagram and rules

![er image](er-diagram.png)

Figure 1. Teammate's original Phase 1 ER diagram. The original PDF is included in the repository.

The SQL names the student key sid, places term in the section key, and includes assignment id in each result. These are the same clarifications used in Phase 1. The domain diagram is unchanged. Phase 2 adds account and grading-state metadata, documented in Section 6.

### Business rules and assumptions

- Each student belongs to one department. Professors may work in multiple departments. A section has one professor, course, department, and term; the professor must work in that department.

- Students enroll in sections, and assignment results belong to enrolled students. A section or assignment can exist before it has results.

- Current grade uses only graded assignment weight: 100 * earned_percentage / graded_weight. With no graded weight, the current grade is unknown.

- A final grade is available only when total weight and graded weight are both 100. Staff can finalize a scheme with assignments totaling exactly 100; assignment changes then require reopening it. Scores can still be entered.

- Remaining units count each distinct completed course once when its final grade is at least 60. This is graduation credit, separate from the standalone Phase 1 GPA example.

## 4. SQL reports

For the examples below, Fall section K is (1, 1001, 1, 2026-Fall). The examples use the supplied sample data; the passing Java tests check all six reports. Reports 1, 2, and 5 prompt for the full section key so repeated terms do not get mixed.

| Menu / report | Purpose and SQL | Example input | Sample result |
| --- | --- | --- | --- |
| 1. Assignment average | AVG across one assignment's results | Fall K, assignment 1 | 60.00% |
| 2. Current grade | Section/enrollment joins and weighted SUM | Fall K, student 101 | 86.00%; 50 graded weight out of 100 |
| 3. Remaining units | Subquery, passed courses, distinct-course units | Student 106 / 101 | 180 / 176 remaining |
| 4. All department courses | Joins with nested NOT EXISTS for every offered course | No input | Students 101, 102, 105 |
| 5. Assignment ordering | Student/result join; grade DESC NULLS LAST | Fall K, assignment 1 | 102: 100; 101: 80; 103: 0 |
| 6. Unsubmitted work | Enrollment/assignment join and result LEFT JOIN | Student 106 | 3 assignments: IDs 1, 2, 3 |

Report 4 checks enrollment, not whether the student passed every course. Report 5 orders existing results; it does not assign numeric ranks. Report 6 includes absent result rows and NULL submission dates, while submitted but ungraded work is not counted as unsubmitted.

### Sample data

sql/sample_data.sql uses fictional names and fixed dates/scores: 3 professors, 3 courses, 2 departments, 4 memberships, 6 students, 5 sections, 11 assignments, 12 enrollments, and 17 results. It includes tied scores, zero grades, unknown grades, late work, repeated terms, and missing submissions.

The extra what-if, target-grade, GPA, distribution, professor-term, and late-submission examples remain in sql/queries.sql. They are standalone psql examples and are not exposed by the six-report application menu.

## 5. GUI

After sign-in, staff use Records to edit the nine domain tables and Reports to run all six queries. Students use My courses and four restricted reports. Requests run in a background worker.

![Records GUI](screenshots/phase2-records.png)

Figure 2. Records tab from the running application.

![Reports GUI](screenshots/phase2-reports.png)

Figure 3. Current-grade report for student 101 in Fall CS166: 86%.

## 6. Access and finalization

Accounts use a random salt and PBKDF2-HMAC-SHA256 with 120,000 iterations. Staff can manage records; a student account is linked to one student ID. Student reports enforce that ID in the JDBC service and allow only enrolled-class averages, not named peer rankings.

| Support relation | Keys and dependencies | Constraints |
| --- | --- | --- |
| app_account(username, salt, password_hash, iterations, role, sid) | PK username determines all other fields | sid FK to student and unique for students; role determines whether sid is required |
| grading_scheme(K, finalized_at) | PK K determines finalized_at | K FK to teach; presence means finalized |

These additions store access and workflow state without duplicating grades. They satisfy 3NF under the listed keys; student-account links cannot refer to missing students.

![Student GUI](screenshots/phase2-student.png)

Figure 4. Student 101 sees their own current grade; the Records tab and other-student reports are unavailable.

Finalization requires at least one assignment and a total weight of exactly 100. Triggers lock the section and reject assignment changes while finalized, including direct SQL. Staff must reopen the scheme to edit assignments. Concurrent edits and finalization are tested.

Database owner credentials and the legacy terminal are trusted staff tools. Privacy is enforced by the application, not PostgreSQL row-level security.

## 7. Testing

Tested locally on November 30, 2026 using PostgreSQL 17.11, JDK 17, and JDBC 42.7.15. Compilation targets Java 8 bytecode; a Java 8 runtime was not tested.

python3 scripts/test_phase2.py --gui creates an isolated temporary PostgreSQL server, loads the data, runs the checks, and removes the server. All 42 database checks, 59 terminal checks, 49 GUI checks, and 26 access/finalization checks passed. The index script also succeeded when applied twice.

![test image](phase2-evidence/test-output.png)

Figure 5. Excerpts from the saved successful test output. Full logs are linked below.

- Successful operations: all insert/update choices, nine delete paths, every search submenu, and all six reports. Tests check persisted records or captured report results.

- Invalid operations: blank fields, bad IDs/dates/ranges, duplicates, missing parents, and referenced-parent deletion. Apostrophes and SQL-looking names stay literal text; numeric SQL-looking input is rejected.

- Failed transactions: a temporary trigger rejects child result creation during assignment and enrollment insertion. Both parent and child rows roll back. Tests remove fixtures and recheck all nine seed-table counts.

The GUI tests use real controls/dialogs with independent JDBC assertions. They check reopening saved data, blocked-search responsiveness, and stale-row clearing. Access tests also check login, ID spoofing, frozen weights, and concurrent finalization/edit behavior. The terminal entrypoint handles invalid choices, EOF, and a missing database. Course-server helpers were not tested locally.

Evidence: [terminal checks](https://github.com/hika583/CS166-yliu954-hshim023/blob/codex/phase2-safety-testing/docs/phase2-java-test-results.txt); [database checks](https://github.com/hika583/CS166-yliu954-hshim023/blob/codex/phase2-safety-testing/docs/phase2-database-test-results.txt); [GUI checks](https://github.com/hika583/CS166-yliu954-hshim023/blob/codex/phase2-safety-testing/docs/phase2-gui-test-results.txt); [access checks](https://github.com/hika583/CS166-yliu954-hshim023/blob/codex/phase2-safety-testing/docs/phase2-access-test-results.txt).

## 8. Indexing

The benchmark uses the exact SQL shapes of reports 5 and 6 with 1,000 fictional students, 10 sections, 200 assignments, 10,000 enrollments, and 198,099 result rows. Fixed SQL formulas generate this separate dataset; no external student data is used.

Each query runs once to warm up and three measured times before and after the new indexes. EXPLAIN (ANALYZE, BUFFERS) uses normal planner settings. The table shows median execution time, excluding planning.

| Report | Before median | After median | Rows |
| --- | --- | --- | --- |
| 5. Assignment ordering | 0.795 ms | 0.397 ms | 990 |
| 6. Unsubmitted work | 0.546 ms | 0.179 ms | 26 |

```text
assign_grade_ranking_idx:
(pid, cid, sectionnumber, term, id, grade DESC NULLS LAST, sid)
assign_student_result_idx:
(sid, pid, cid, sectionnumber, term, id, turnindate)
```

![plan image](phase2-evidence/index-plans.png)

Figure 6. Excerpts from the first measured EXPLAIN plans. These individual timings differ from the medians above.

The ranking index covers the assignment lookup; it still sorts after joining student names. The student-result index replaces repeated assignment-first lookups with one student range scan. Ranking returns the same 990 rows, and missing work returns the same 26 rows.

Each new index uses about 11 MB on this fixture. Inserts and updates now maintain those indexes. VACUUM enables the measured index-only scans; recent writes and a small dataset can reduce the benefit. These are warm-cache results from one machine.

Evidence: [full EXPLAIN output](https://github.com/hika583/CS166-yliu954-hshim023/blob/codex/phase2-safety-testing/docs/phase2-indexing-results.txt); [benchmark setup output](https://github.com/hika583/CS166-yliu954-hshim023/blob/codex/phase2-safety-testing/docs/phase2-benchmark-load.txt).

## 9. Setup and handoff

Use JDK 8+ and PostgreSQL server/client tools. The JDBC driver is included. Set JAVA_HOME when needed; local tests used JDK 17.

From the repository root, with PostgreSQL running, use a new empty database. --setup creates the first staff login with a password you choose; later runs create linked student logins.

```sh
createdb "${USER}_project_DB"
psql -X -v ON_ERROR_STOP=1 -d "${USER}_project_DB" -f sql/load.sql
psql -X -v ON_ERROR_STOP=1 -d "${USER}_project_DB" -f sql/create_indexes.sql
PGPORT=5432 ./interface/compile.sh --setup
PGPORT=5432 ./interface/compile.sh --gui
```

PGHOST defaults to localhost, PGPORT to 31280, DB_USER to USER, and DB_NAME to ${DB_USER}_project_DB. Use port 5432 locally. PGPASSWORD supplies the database password if required.

Run the isolated checks from a desktop session (omit --gui for terminal/database checks only):

```sh
python3 scripts/test_phase2.py --gui
```

Repeat the performance comparison in another empty database:

```sh
createdb cs166_benchmark
psql -X -v ON_ERROR_STOP=1 -d cs166_benchmark -f sql/benchmark_data.sql
psql -X -v ON_ERROR_STOP=1 -d cs166_benchmark -f sql/benchmark_indexes.sql
```

School SSH responded but rejected the available authentication. Server execution remains unverified. The README and demo guide contain the school setup and 15-minute presentation steps.

### Handoff

Local implementation and automated testing are complete. School-server verification needs the operator's SSH sign-in. Both members still need to rehearse and present the demo.

### Project files and references

GUI starter: instructor-provided IMDbExplorer.java.

[Repository and setup README](https://github.com/hika583/CS166-yliu954-hshim023/tree/codex/phase2-safety-testing); [original ER diagram](https://github.com/hika583/CS166-yliu954-hshim023/blob/codex/phase2-safety-testing/output/CS166_Phase1/ER_Diagram.pdf); [Phase 1 schema](https://github.com/hika583/CS166-yliu954-hshim023/blob/codex/phase2-safety-testing/sql/create_tables.sql); [JDBC driver source and license](https://github.com/hika583/CS166-yliu954-hshim023/blob/codex/phase2-safety-testing/interface/lib/README.md); [PostgreSQL EXPLAIN documentation](https://www.postgresql.org/docs/17/using-explain.html).
