import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Arrays;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Access and grading-scheme checks for the disposable database used by test_phase2.py. */
public class AccessIntegrationTest {
    private interface Check { void run() throws Exception; }
    private static final String STAFF_PASSWORD = "TestStaff#166";
    private static final String STUDENT_PASSWORD = "TestStudent#166";
    private static final Object[] FALL = {9701, 9703, 1, "2028-Fall"};
    private static final Object[] WINTER = {9701, 9703, 1, "2029-Winter"};
    private static final Object[] SEED_SECTION = {1, 1001, 1, "2026-Fall"};
    private static Connection db;
    private static GradeDatabase app;
    private static int passed;

    public static void main(String[] args) throws Exception {
        if (!"true".equals(System.getenv("CS166_TEST_DATABASE")) || args.length != 3 || !"cs166_test".equals(args[0])) {
            throw new IllegalArgumentException("Run AccessIntegrationTest cs166_test <port> <user> with CS166_TEST_DATABASE=true.");
        }
        String host = System.getenv("PGHOST");
        if (host == null || host.trim().isEmpty()) host = "localhost";
        String password = System.getenv("PGPASSWORD");
        Class.forName("org.postgresql.Driver");
        try (Connection connection = DriverManager.getConnection(
                "jdbc:postgresql://" + host + ":" + args[1] + "/" + args[0], args[2], password == null ? "" : password);
                GradeDatabase application = new GradeDatabase(args[0], args[1], args[2])) {
            db = connection;
            app = application;
            verifySeed();
            equal("0", value("SELECT count(*) FROM app_account"), "Account tests need an empty account table");
            equal("0", value("SELECT count(*) FROM grading_scheme"), "Scheme tests need an empty scheme table");
            try {
                authentication();
                studentAccess();
                staffRecords();
                schemes();
                concurrentSchemes();
            } finally { cleanup(); }
            verifySeed();
            equal("0", value("SELECT count(*) FROM app_account"), "Test accounts removed");
            equal("0", value("SELECT count(*) FROM grading_scheme"), "Test schemes removed");
        }
        System.out.println("Access integration checks passed: " + passed);
    }

    private static void authentication() throws Exception {
        test("logged-out users cannot read records or run reports", () -> {
            require(app.session() == null, "New connection starts logged out");
            require(!app.hasAccounts(), "No accounts should exist yet");
            denied(() -> app.list(GradeDatabase.Entity.STUDENT, ""));
            denied(() -> app.report(GradeDatabase.Report.REMAINING_UNITS, new Object[] {101}));
            denied(() -> app.studentCourses());
        });
        test("first staff account can be created only once", () -> {
            withPassword(STAFF_PASSWORD, password -> app.bootstrapStaff("staff", password));
            require(app.hasAccounts(), "Bootstrap stores the account");
            denied(() -> withPassword(STAFF_PASSWORD, password -> app.bootstrapStaff("anotherstaff", password)));
            equal("1", value("SELECT count(*) FROM app_account"), "Only the original staff account exists");
        });
        test("wrong passwords and unknown users do not create a session", () -> {
            app.logout();
            denied(() -> login("staff", "WrongPassword#166"));
            require(app.session() == null, "Wrong password must stay logged out");
            denied(() -> login("missinguser", STAFF_PASSWORD));
            require(app.session() == null, "Unknown username must stay logged out");
            denied(() -> login("' OR 1=1 --", STAFF_PASSWORD));
        });
        test("staff login creates the expected session", () -> {
            login("staff", STAFF_PASSWORD);
            require(app.session() != null && app.session().staff, "Staff role expected");
            equal("staff", app.session().username, "Session username");
            require(app.list(GradeDatabase.Entity.STUDENT, "").rows.size() == 6, "Staff may browse records");
        });
        test("staff creates student accounts with unique usernames", () -> {
            withPassword(STUDENT_PASSWORD, password -> app.createStudentAccount("student101", password, 101));
            withPassword(STUDENT_PASSWORD, password -> app.createStudentAccount("student106", password, 106));
            denied(() -> withPassword(STUDENT_PASSWORD, password -> app.createStudentAccount("student101", password, 102)));
            denied(() -> withPassword(STUDENT_PASSWORD, password -> app.createStudentAccount("invalidstudent", password, 999999)));
            equal("3", value("SELECT count(*) FROM app_account"), "Invalid account inserts leave no row");
        });
        test("account passwords are salted hashes rather than plaintext", () -> {
            String hash101 = value("SELECT password_hash FROM app_account WHERE username='student101'");
            String hash106 = value("SELECT password_hash FROM app_account WHERE username='student106'");
            String salt101 = value("SELECT salt FROM app_account WHERE username='student101'");
            String salt106 = value("SELECT salt FROM app_account WHERE username='student106'");
            require(hash101 != null && hash101.length() >= 32 && !hash101.contains(STUDENT_PASSWORD), "Stored password must be a hash");
            require(!hash101.equals(hash106), "The same password should have different salted hashes");
            require(salt101 != null && !salt101.isEmpty() && !salt101.equals(salt106), "Accounts need independent salts");
            require(Integer.parseInt(value("SELECT iterations FROM app_account WHERE username='student101'")) > 1000, "Password hashing uses repeated work");
        });
    }

    private static void studentAccess() throws Exception {
        app.logout();
        login("student101", STUDENT_PASSWORD);
        test("student session and course list belong to the logged-in student", () -> {
            require(app.session() != null && !app.session().staff, "Student role expected");
            equal("101", String.valueOf(app.session().sid), "Fixed session student ID");
            GradeDatabase.Rows courses = app.studentCourses();
            require(courses.rows.size() == 4, "Student101 has four enrolled sections");
            for (Object[] row : courses.rows) {
                Object pid = cell(courses, row, "pid"), cid = cell(courses, row, "cid");
                Object section = cell(courses, row, "sectionnumber"), term = cell(courses, row, "term");
                equal("1", value("SELECT count(*) FROM enroll WHERE sid=101 AND pid=? AND cid=? AND sectionnumber=? AND term=?",
                        pid, cid, section, term), "Every displayed course is the student's own enrollment");
            }
        });
        test("students cannot browse or mutate any record table", () -> {
            for (GradeDatabase.Entity entity : GradeDatabase.Entity.values()) denied(() -> app.list(entity, ""));
            denied(() -> app.insert(GradeDatabase.Entity.PROFESSOR, new Object[] {9799, "Denied"}));
            denied(() -> app.update(GradeDatabase.Entity.STUDENT, new Object[] {101, "Denied", 10, 180}));
            denied(() -> app.delete(GradeDatabase.Entity.PROFESSOR, new Object[] {1, "Ada Moreno"}));
            equal("Alex Rivera", value("SELECT name FROM student WHERE sid=101"), "Student records are unchanged");
        });
        test("students cannot create accounts or change grading schemes", () -> {
            denied(() -> withPassword(STUDENT_PASSWORD, password -> app.createStudentAccount("notallowed", password, 102)));
            denied(() -> app.schemeStatus(SEED_SECTION));
            denied(() -> app.finalizeScheme(SEED_SECTION));
            denied(() -> app.reopenScheme(SEED_SECTION));
        });
        test("student grade, units and missing-work reports use their own ID", () -> {
            GradeDatabase.Rows grade = app.report(GradeDatabase.Report.CURRENT_GRADE, new Object[] {1, 1001, 1, "2026-Fall", 101});
            number("86", cell(grade, grade.rows.get(0), "current_grade"), "Own current grade");
            GradeDatabase.Rows units = app.report(GradeDatabase.Report.REMAINING_UNITS, new Object[] {101});
            number("164", cell(units, units.rows.get(0), "remaining_units"), "Own remaining units");
            GradeDatabase.Rows missing = app.report(GradeDatabase.Report.UNSUBMITTED, new Object[] {101});
            require(missing.rows.size() == 2, "Own missing-work report has two assignments");
        });
        test("student report IDs cannot be replaced with another student's ID", () -> {
            denied(() -> app.report(GradeDatabase.Report.CURRENT_GRADE, new Object[] {1, 1001, 1, "2026-Fall", 102}));
            denied(() -> app.report(GradeDatabase.Report.REMAINING_UNITS, new Object[] {102}));
            denied(() -> app.report(GradeDatabase.Report.UNSUBMITTED, new Object[] {102}));
            denied(() -> app.report(GradeDatabase.Report.CURRENT_GRADE, new Object[] {3, 2001, 1, "2026-Fall", 101}));
        });
        test("students see an enrolled assignment's aggregate without peer identities", () -> {
            GradeDatabase.Rows average = app.report(GradeDatabase.Report.AVERAGE, new Object[] {1, 1001, 1, "2026-Fall", 1});
            require(average.rows.size() == 1 && average.columns.length == 1, "Only one aggregate value is returned");
            equal("avg_grade", average.columns[0], "No peer identifier column");
            number("60", average.rows.get(0)[0], "Assignment aggregate");
            denied(() -> app.report(GradeDatabase.Report.AVERAGE, new Object[] {3, 2001, 1, "2026-Fall", 1}));
        });
        test("student reports do not expose class rankings or department-wide student lists", () -> {
            denied(() -> app.report(GradeDatabase.Report.ASSIGNMENT_ORDER, new Object[] {1, 1001, 1, "2026-Fall", 1}));
            denied(() -> app.report(GradeDatabase.Report.ALL_DEPARTMENT_COURSES, new Object[0]));
        });
        test("a second student sees only their own ungraded work", () -> {
            app.logout();
            login("student106", STUDENT_PASSWORD);
            GradeDatabase.Rows grade = app.report(GradeDatabase.Report.CURRENT_GRADE, new Object[] {1, 1001, 1, "2026-Fall", 106});
            require(cell(grade, grade.rows.get(0), "current_grade") == null, "Ungraded work stays unknown");
            require(app.studentCourses().rows.size() == 1, "Student106 sees only one own section");
            require(app.report(GradeDatabase.Report.UNSUBMITTED, new Object[] {106}).rows.size() == 3, "Missing result rows remain visible");
            app.logout();
            require(app.session() == null, "Logout clears the session");
            denied(() -> app.studentCourses());
        });
        login("staff", STAFF_PASSWORD);
    }

    private static void staffRecords() throws Exception {
        test("staff can create, update and delete a record", () -> {
            app.insert(GradeDatabase.Entity.PROFESSOR, new Object[] {9701, "Access Test"});
            app.update(GradeDatabase.Entity.PROFESSOR, new Object[] {9701, "Access Test Updated"});
            equal("Access Test Updated", value("SELECT name FROM professor WHERE pid=9701"), "Staff update persisted");
            app.insert(GradeDatabase.Entity.PROFESSOR, new Object[] {9798, "Delete Test"});
            app.delete(GradeDatabase.Entity.PROFESSOR, new Object[] {9798, "Delete Test"});
            equal("0", value("SELECT count(*) FROM professor WHERE pid=9798"), "Staff delete persisted");
        });
        app.insert(GradeDatabase.Entity.COURSE, new Object[] {9703, 333, 4});
        app.insert(GradeDatabase.Entity.DEPARTMENT, new Object[] {9702, "Access Test Department", 9701});
        app.insert(GradeDatabase.Entity.STUDENT, new Object[] {9704, "Access Test Student", 9702, 180});
        app.insert(GradeDatabase.Entity.TEACH, append(FALL, 9702));
        app.insert(GradeDatabase.Entity.TEACH, append(WINTER, 9702));
    }

    private static void schemes() throws Exception {
        test("an empty grading scheme cannot be finalized", () -> {
            equal("Draft", app.schemeStatus(WINTER), "New scheme starts as draft");
            denied(() -> app.finalizeScheme(WINTER));
            equal("Draft", app.schemeStatus(WINTER), "Failed finalization leaves a draft");
            sqlDenied("INSERT INTO grading_scheme(pid,cid,sectionnumber,term,finalized_at) VALUES(9701,9703,1,'2029-Winter',CURRENT_TIMESTAMP)", "23514");
        });
        app.insert(GradeDatabase.Entity.ASSIGNMENT, append(FALL, 1, new BigDecimal("50"), null));
        test("a grading scheme below100 cannot be finalized through either SQL or the application", () -> {
            denied(() -> app.finalizeScheme(FALL));
            sqlDenied("INSERT INTO grading_scheme(pid,cid,sectionnumber,term,finalized_at) "
                + "VALUES(9701,9703,1,'2028-Fall',CURRENT_TIMESTAMP) ON CONFLICT(pid,cid,sectionnumber,term) DO UPDATE SET finalized_at=EXCLUDED.finalized_at", "23514");
            equal("Draft", app.schemeStatus(FALL), "Underweight scheme remains draft");
        });
        app.insert(GradeDatabase.Entity.ASSIGNMENT, append(FALL, 2, new BigDecimal("60"), null));
        test("a grading scheme above100 cannot be finalized", () -> {
            denied(() -> app.finalizeScheme(FALL));
            equal("Draft", app.schemeStatus(FALL), "Overweight scheme remains draft");
        });
        app.update(GradeDatabase.Entity.ASSIGNMENT, append(FALL, 2, new BigDecimal("50"), null));
        test("a grading scheme totaling100 can be finalized", () -> {
            app.finalizeScheme(FALL);
            equal("Finalized", app.schemeStatus(FALL), "Scheme status after finalization");
            equal("1", value("SELECT count(*) FROM grading_scheme WHERE pid=9701 AND term='2028-Fall' AND finalized_at IS NOT NULL"), "Finalization persisted");
        });
        test("finalization freezes assignment inserts updates and deletes in the application", () -> {
            denied(() -> app.insert(GradeDatabase.Entity.ASSIGNMENT, append(FALL, 3, new BigDecimal("5"), null)));
            denied(() -> app.update(GradeDatabase.Entity.ASSIGNMENT, append(FALL, 1, new BigDecimal("50"), java.sql.Date.valueOf("2028-12-01"))));
            denied(() -> app.delete(GradeDatabase.Entity.ASSIGNMENT, append(FALL, 2, new BigDecimal("50"), null)));
            equal("2", value("SELECT count(*) FROM assignment WHERE pid=9701"), "Frozen assignments are unchanged");
        });
        test("database triggers also freeze direct SQL assignment changes", () -> {
            sqlDenied("INSERT INTO assignment(pid,cid,sectionnumber,term,id,weight) VALUES(9701,9703,1,'2028-Fall',3,5)", "55000");
            sqlDenied("UPDATE assignment SET duedate='2028-12-01' WHERE pid=9701 AND term='2028-Fall' AND id=1", "55000");
            sqlDenied("DELETE FROM assignment WHERE pid=9701 AND term='2028-Fall' AND id=2", "55000");
            equal(null, value("SELECT duedate FROM assignment WHERE pid=9701 AND id=1"), "Failed SQL edit leaves the date unchanged");
        });
        test("finalized schemes still accept grades without changing their weights", () -> {
            app.insert(GradeDatabase.Entity.ENROLL, append(FALL, 9704));
            app.update(GradeDatabase.Entity.ASSIGN, append(FALL, 1, 9704, new BigDecimal("0"), null));
            GradeDatabase.Rows grade = app.report(GradeDatabase.Report.CURRENT_GRADE, append(FALL, 9704));
            number("0", cell(grade, grade.rows.get(0), "current_grade"), "Recorded zero while finalized");
            app.update(GradeDatabase.Entity.ASSIGN, append(FALL, 1, 9704, new BigDecimal("90"), null));
            grade = app.report(GradeDatabase.Report.CURRENT_GRADE, append(FALL, 9704));
            number("90", cell(grade, grade.rows.get(0), "current_grade"), "Derived grade updates while finalized");
        });
        test("reopening a scheme allows assignment edits again", () -> {
            app.reopenScheme(FALL);
            equal("Draft", app.schemeStatus(FALL), "Reopened status");
            app.update(GradeDatabase.Entity.ASSIGNMENT, append(FALL, 1, new BigDecimal("40"), java.sql.Date.valueOf("2028-12-01")));
            number("40", value("SELECT weight FROM assignment WHERE pid=9701 AND id=1"), "Draft weight may change");
            denied(() -> app.finalizeScheme(FALL));
            app.update(GradeDatabase.Entity.ASSIGNMENT, append(FALL, 1, new BigDecimal("50"), null));
            app.finalizeScheme(FALL);
            equal("Finalized", app.schemeStatus(FALL), "Scheme can be finalized again at100");
        });
        test("a failed SQL edit rolls back the surrounding transaction", () -> {
            db.setAutoCommit(false);
            try {
                execute("UPDATE professor SET name='Must Roll Back' WHERE pid=9701");
                sqlDenied("UPDATE assignment SET weight=40 WHERE pid=9701 AND id=1", "55000");
            } finally {
                try { db.rollback(); }
                finally { db.setAutoCommit(true); }
            }
            equal("Access Test Updated", value("SELECT name FROM professor WHERE pid=9701"), "Earlier transaction changes were rolled back");
            equal("Finalized", app.schemeStatus(FALL), "Finalized status remains intact");
        });
        app.reopenScheme(FALL);
    }

    private static void concurrentSchemes() throws Exception {
        test("a concurrent assignment edit waits for finalization then rejects the frozen scheme", () -> {
            parallelRejection(
                "INSERT INTO grading_scheme(pid,cid,sectionnumber,term) VALUES(9701,9703,1,'2028-Fall')",
                "UPDATE assignment SET weight=49 WHERE pid=9701 AND term='2028-Fall' AND id=1", "55000");
            equal("Finalized", app.schemeStatus(FALL), "Concurrent finalization persisted");
            number("50", value("SELECT weight FROM assignment WHERE pid=9701 AND id=1"), "Blocked weight edit did not slip through");
            app.reopenScheme(FALL);
        });
        test("concurrent finalization waits for a weight edit and checks the committed total", () -> {
            parallelRejection(
                "UPDATE assignment SET weight=49 WHERE pid=9701 AND term='2028-Fall' AND id=1",
                "INSERT INTO grading_scheme(pid,cid,sectionnumber,term) VALUES(9701,9703,1,'2028-Fall')", "23514");
            equal("Draft", app.schemeStatus(FALL), "A committed total99 must remain draft");
            number("49", value("SELECT weight FROM assignment WHERE pid=9701 AND id=1"), "The first transaction committed its edit");
            app.update(GradeDatabase.Entity.ASSIGNMENT, append(FALL, 1, new BigDecimal("50"), null));
        });
    }

    private static void parallelRejection(String firstSql, String waitingSql, String expectedState) throws Exception {
        String password = System.getenv("PGPASSWORD");
        try (Connection other = DriverManager.getConnection(db.getMetaData().getURL(), db.getMetaData().getUserName(),
                                                           password == null ? "" : password)) {
            int backend;
            try (PreparedStatement statement = other.prepareStatement("SELECT pg_backend_pid()"); ResultSet result = statement.executeQuery()) {
                result.next(); backend = result.getInt(1);
            }
            db.setAutoCommit(false);
            try {
                execute(firstSql);
                FutureTask<String> waiting = new FutureTask<>(() -> {
                    try (PreparedStatement statement = other.prepareStatement(waitingSql)) {
                        statement.setQueryTimeout(10);
                        statement.executeUpdate();
                        return null;
                    } catch (java.sql.SQLException error) { return error.getSQLState(); }
                });
                Thread worker = new Thread(waiting, "grading-scheme-concurrency-test");
                worker.setDaemon(true); worker.start();
                long timeout = System.currentTimeMillis() + 5000;
                boolean blocked = false;
                while (!waiting.isDone() && System.currentTimeMillis() < timeout) {
                    blocked = Integer.parseInt(value("SELECT count(*) FROM pg_locks WHERE pid=? AND NOT granted", backend)) > 0;
                    if (blocked) break;
                    Thread.sleep(25);
                }
                require(blocked, "The second database session must wait on the section lock");
                db.commit();
                equal(expectedState, waiting.get(5, TimeUnit.SECONDS), "Concurrent statement rejection after the lock is released");
            } finally {
                try { db.rollback(); }
                finally { db.setAutoCommit(true); }
            }
        }
    }

    private interface PasswordAction { void run(char[] password) throws Exception; }
    private static void withPassword(String text, PasswordAction action) throws Exception {
        char[] password = text.toCharArray();
        try { action.run(password); }
        finally { Arrays.fill(password, '\0'); }
    }

    private static void login(String username, String password) throws Exception {
        withPassword(password, chars -> app.login(username, chars));
    }

    private static Object[] append(Object[] start, Object... rest) {
        Object[] values = Arrays.copyOf(start, start.length + rest.length);
        System.arraycopy(rest, 0, values, start.length, rest.length);
        return values;
    }

    private static Object cell(GradeDatabase.Rows rows, Object[] row, String name) {
        for (int i = 0; i < rows.columns.length; i++) if (name.equals(rows.columns[i])) return row[i];
        throw new AssertionError("Missing result column: " + name);
    }

    private static String value(String sql, Object... values) throws Exception {
        try (PreparedStatement statement = db.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            try (ResultSet rows = statement.executeQuery()) { return rows.next() ? rows.getString(1) : null; }
        }
    }

    private static void execute(String sql) throws Exception {
        try (PreparedStatement statement = db.prepareStatement(sql)) { statement.executeUpdate(); }
    }

    private static void denied(Check check) throws Exception {
        try { check.run(); }
        catch (java.sql.SQLException | IllegalArgumentException | SecurityException expected) {
            require(expected.getMessage() != null && !expected.getMessage().trim().isEmpty(), "Rejected operation needs an explanation");
            return;
        }
        throw new AssertionError("Operation should have been rejected");
    }

    private static void sqlDenied(String sql, String state) throws Exception {
        try { execute(sql); }
        catch (java.sql.SQLException expected) {
            equal(state, expected.getSQLState(), "Database trigger rejection");
            return;
        }
        throw new AssertionError("Database trigger should have rejected the statement");
    }

    private static void verifySeed() throws Exception {
        String[] tables = {"professor", "course", "department", "worksin", "student", "teach", "assignment", "enroll", "assign"};
        int[] counts = {3, 3, 2, 4, 6, 5, 11, 12, 17};
        for (int i = 0; i < tables.length; i++) equal(Integer.toString(counts[i]), value("SELECT count(*) FROM " + tables[i]), "Seed count for " + tables[i]);
        equal("0", value("SELECT count(*) FROM professor WHERE pid>=9700"), "Fixture IDs must be unused");
    }

    private static void cleanup() throws Exception {
        db.setAutoCommit(false);
        try {
            String[] sql = {
                "DELETE FROM grading_scheme WHERE pid=9701", "DELETE FROM assign WHERE pid=9701",
                "DELETE FROM assignment WHERE pid=9701", "DELETE FROM enroll WHERE pid=9701",
                "DELETE FROM teach WHERE pid=9701", "DELETE FROM student WHERE sid=9704",
                "DELETE FROM worksin WHERE did=9702", "DELETE FROM department WHERE did=9702",
                "DELETE FROM course WHERE cid=9703", "DELETE FROM professor WHERE pid IN(9701,9798,9799)",
                "DELETE FROM app_account WHERE username IN('staff','student101','student106','anotherstaff','invalidstudent','notallowed')"
            };
            for (String statement : sql) execute(statement);
            db.commit();
        } catch (Exception error) { db.rollback(); throw error; }
        finally { db.setAutoCommit(true); }
    }

    private static void test(String name, Check check) throws Exception {
        check.run(); passed++;
        System.out.println("PASS: " + name);
    }

    private static void number(String expected, Object actual, String message) {
        require(actual != null && new BigDecimal(expected).compareTo(new BigDecimal(actual.toString())) == 0,
                message + ": expected " + expected + ", got " + actual);
    }

    private static void equal(String expected, String actual, String message) {
        require(expected == null ? actual == null : expected.equals(actual), message + ": expected " + expected + ", got " + actual);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
