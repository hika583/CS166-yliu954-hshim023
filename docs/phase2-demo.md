# Phase 2 demo

Use a fresh private database for the demo. Keep the existing course database out
of the run. The guide is prepared; a team rehearsal has not been performed.

## Before the demo

From the project folder, with PostgreSQL running and a desktop JDK selected:

```sh
export PGHOST="${PGHOST:-localhost}"
export PGPORT="${PGPORT:-5432}"
export DB_USER="${DB_USER:-$USER}"
export PGUSER="$DB_USER"
export DB_NAME="cs166_phase2_demo_$(date +%Y%m%d_%H%M%S)"
createdb "$DB_NAME"
psql -X -v ON_ERROR_STOP=1 -d "$DB_NAME" -f sql/load.sql
psql -X -v ON_ERROR_STOP=1 -d "$DB_NAME" -f sql/create_indexes.sql
printf 'Demo database: %s\n' "$DB_NAME"
```

Create the demo logins in the terminal before opening the GUI:

```sh
./interface/compile.sh --setup
./interface/compile.sh --setup
./interface/compile.sh --gui
```

The first setup run bootstraps the first staff account. Choose `staff` as its
username and set your own password. On the second run, authenticate as that
staff account and create a student login named `student101`, linked to student
ID 101. These are suggested usernames, not built-in accounts. There are no
default passwords. Keep both passwords private; do not put them on a slide or
in a screenshot. Verify both logins before starting the timer.

`sql/load.sql` includes the Phase 2 feature migration for accounts and scheme
status. Do not run the load script again in the same database.

Run the seed reports before adding demo records. Confirm that these fixture IDs
are unused in the fresh database:

| Record | Demo value |
| --- | --- |
| Professor | 9901, Demo Professor |
| Course | 9902, course number 199, 4 units |
| Department | 9904, Demo Department, manager professor 9901 |
| Student | 9903, Demo Student, department 9904, 180 required units |
| Department membership | professor 9901, department 9904; created with the department |
| Section | professor 9901, course 9902, section 1, 2028-Fall, department 9904 |
| Assignment 1 | demo section, ID 1, weight 40, blank due date |
| Assignment 2 | demo section, ID 2, weight 50, blank due date |

Prepare the professor, department, course, section, and two assignments before
the timed demo. Department creation also adds its manager membership; do not
insert that membership twice. Leave student 9903 absent so its CRUD steps
happen live. The demo section starts with 90 total weight. Its separate
department keeps the six seed report results unchanged.

Keep the report, ER diagram, test output, and indexing notes open. Check that the
demo window fits on the display and that nobody else's desktop content is in
view. A text-only SSH session cannot display the Swing window by itself.

## 15-minute run

| Time | Presenter | What to show |
| --- | --- | --- |
| 0:00-2:00 | Yilin | Purpose, original ER diagram, nine relations, and the section/assignment keys. Explain that results must match both an assignment and an enrollment. |
| 2:00-6:00 | Hikaru | Staff Records workflow: add student 9903, search for it, sort the table, select it, change its name, save, and delete it. Point out fixed key fields, success messages, and the nine table choices. |
| 6:00-9:00 | Yilin | Run the six seed reports using the inputs below. Explain what each result means. |
| 9:00-11:00 | Hikaru | Sign out and sign in as `student101`. Show **My courses** and **Reports**: only that student's course results, current grade, remaining units, missing work, and an enrolled class's assignment average. Show that staff editing and named peer reports are unavailable. |
| 11:00-13:00 | Yilin | Return to staff. Select the demo row in **Sections**. Use **Finalize weights** to reject a 90% scheme, correct it to 100%, finalize it, reject an assignment change, and use **Reopen weights**. Show one integrity error without losing existing records. |
| 13:00-14:00 | Hikaru | Show the two indexes and actual before/after EXPLAIN results. Mention the larger separate dataset and the write/storage cost. |
| 14:00-15:00 | Both | State the local and school-server verification status accurately, recap each person's contribution, and leave the app ready for questions. |

## Six report inputs

The seed section key is **professor 1, course 1001, section 1, 2026-Fall**.
Assignment IDs repeat in other terms, so enter the whole key.

| Report | Input | Expected seed result |
| --- | --- | --- |
| Assignment average | Seed section, assignment 1 | 60.00% |
| Current course grade | Seed section, student 101 | 86.00%; 50 graded weight out of 100 |
| Remaining units | Student 101, then 106 | 164, then 176 |
| Every department course | No input | Students 101, 102, 105 |
| Assignment ordering | Seed section, assignment 1 | 102: 100; 101: 80; 103: 0 |
| Unsubmitted work | Student 106 | Assignments 1, 2, 3 in the seed section |

Current grade uses only graded weight. Zero is a real grade; blank is unknown.
The department report checks enrollment, not whether a student passed every
course. Assignment ordering lists existing results rather than numeric ranks.
Missing work includes an assignment with no result row.

Student 101 should see their own individual reports and the assignment average,
with that student's identity fixed by login. The class average is available only
for a section in which that student is enrolled. Students cannot request another
student's grades or view the named class ranking or department-wide report.
Run those last two reports while signed in as staff.

## Finalization and error steps

Use only the demo section **(9901, 9902, 1, 2028-Fall)** for weight changes.

1. In **Sections**, select the demo section and show its **Draft** status.
   With weights 40 and 50, click **Finalize weights**. The 90% total must be
   rejected.
2. Change assignment 2 from 50 to 60. Select the demo section again and click
   **Finalize weights**. Show its **Finalized** status.
3. Try changing assignment 1 from 40 to 35. The finalized scheme must prevent
   the assignment change. Do not use an invalid percentage for this step; the
   point is to show the finalized-scheme rule.
4. Select the demo section and click **Reopen weights**. Show **Draft** status
   and that assignment editing is available again. Keep the weights at 40 and
   60. Finalization freezes assignment changes; recording scores remains allowed.
5. In Professors, try deleting seed professor 1. Existing memberships and
   teaching records must block the deletion. Dismiss the error and confirm the
   professor is still present.

For a quick input error, enter grade 101 and show the validation message. Keep
the seed grades unchanged so the report results above remain reproducible.
Final grades remain calculated from the weights and recorded scores; finalizing
does not create a separately stored final-grade value.

## Indexing reference

| Query | Before median | After median | Rows |
| --- | --- | --- | --- |
| Assignment ordering | 0.795 ms | 0.397 ms | 990 |
| Missing submissions | 0.546 ms | 0.179 ms | 26 |

These are the saved warm-cache measurements on the separate generated dataset,
not timings from the live six-student demo database. Each new index used about
11 MB. The ranking query still sorts after joining student names.

See [indexing notes](phase2-indexing.md) and
[saved plans](phase2-indexing-results.txt). Do not build the benchmark dataset
inside the application database during the demo.

## School-server status

The current SSH check reached both configured school hosts, but neither
accepted the available noninteractive credentials:

```text
cs166lab: Permission denied (publickey,gssapi-keyex,gssapi-with-mic,password).
bolt:     Permission denied (publickey,gssapi-keyex,gssapi-with-mic,password).
```

No remote command ran, no files were uploaded, and no school database was
changed. School-server validation remains pending an authenticated login.
Do not describe the local tests as a school-server pass.

After login is available, first inspect the Java/PostgreSQL environment, helper
commands, current data directory, and free space. Use a new private directory,
database, and port for validation. Do not initialize over the existing lab
cluster or run the lab creation helper against a retained database. The final
source snapshot must be ready before uploading and running the server checks.

## Cleanup

Close the GUI. If the database name is still the exact fresh demo database
created above, remove that whole private database. This also removes all demo
fixtures and accounts without touching the seed database used elsewhere.

```sh
case "$DB_NAME" in
  cs166_phase2_demo_[0-9]*) dropdb -- "$DB_NAME" ;;
  *) printf 'Not removing database: %s\n' "$DB_NAME" ;;
esac
unset DB_NAME
```

Keep the report, source, and saved verification logs. If the demo is interrupted,
reuse only this private database or make another fresh one; do not reset an
existing course database to recover the presentation.
