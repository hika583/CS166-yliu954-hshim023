# Indexing

The benchmark uses the same SQL as Java menu options 5 and 6. It keeps the
original primary-key indexes, `enroll_sid_idx`, and `worksin_did_idx` as the
baseline. It then adds the two indexes in `sql/create_indexes.sql`.

- `assign_grade_ranking_idx` starts with the assignment's full section/ID key,
  then stores grade descending and student ID. This can find one assignment's
  results without scanning the other assignments, and contains the result
  columns needed before joining student names.
- `assign_student_result_idx` starts with student ID and includes the result
  identity and submission date. It can find one student's results in one range
  instead of finding them through the assignment-first primary key.

The second index includes all results, not just NULL submission dates. The
missing-work query must distinguish submitted work from absent result rows;
filtering submitted rows out before its left join would give wrong answers.

## Run

Use a new empty database, separate from the application data:

```sh
createdb cs166_benchmark
psql -X -v ON_ERROR_STOP=1 -d cs166_benchmark -f sql/benchmark_data.sql
psql -X -v ON_ERROR_STOP=1 -d cs166_benchmark -f sql/benchmark_indexes.sql > benchmark-results.txt
```

The fixture has 1,000 fictional students, 10 sections, 200 assignments, 10,000
enrollments, and 198,099 results. Fixed formulas create decimal grades,
missing rows, unsubmitted work, and submitted but ungraded work. No external
data is used. The fixture rejects a nonempty database and does not drop data.

Each query runs once to warm up, then three measured times before and after.
The script uses `EXPLAIN (ANALYZE, BUFFERS)` without changing planner settings
or adding a LIMIT. Use the median of the three measured execution times.
The queries are re-prepared between groups so both start with fresh statements.

## Results

Measured locally on November 30, 2026 with PostgreSQL 17.11. The full output is
in [phase2-indexing-results.txt](phase2-indexing-results.txt). Each value below
is execution time in milliseconds, excluding planning time.

| Query | Before, three warm runs | After, three warm runs | Median before -> after |
| --- | --- | --- | --- |
| Assignment ranking | 0.874, 0.713, 0.795 | 0.391, 0.398, 0.397 | 0.795 -> 0.397 ms |
| Unsubmitted work | 0.546, 0.512, 0.553 | 0.179, 0.185, 0.164 | 0.546 -> 0.179 ms |

Ranking returned 990 rows before and after. Its result lookup changed from an
`assign_pkey` index scan to an index-only scan using
`assign_grade_ranking_idx`, with zero heap fetches. Shared buffer hits dropped
from 1,011 to 20 in the first measured plan. A sort still runs after the hash
join with student names; the measured benefit is not sort elimination.

Unsubmitted work returned the same 26 rows. The original plan made 200 lookups
through `assign_pkey`. The indexed plan reads the student's 190 existing result
rows through `assign_student_result_idx`, then uses a hash left join. Shared
buffer hits dropped from 813 to 28 in the first measured plan. Missing result
rows still count as unsubmitted work.

Both new indexes used 11 MB, or about 22 MB together, on this fixture. The
`VACUUM (ANALYZE)` in the setup enables index-only scans without heap fetches.
Recent writes can reduce that benefit until vacuum updates visibility data.
These are small, warm-cache timings on one machine; the course server and the
small Phase 1 seed may choose different plans or show little improvement.

Indexes take disk space and add work to inserts, updates, and deletes. Grade
updates also change the ranking index; submission-date updates change the
student-result index. These two are retained because the measured plans use
them for the two application reports. The other queries keep the existing
primary-key and Phase 1 indexes.
