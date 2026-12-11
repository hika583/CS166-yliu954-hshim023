import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/** Run against a fresh database loaded with sql/load.sql. */
public class IntegrationTest {
    private interface Check { void run() throws Exception; }
    private static EmbeddedSQL app;
    private static Connection db;
    private static int passed;
    private static String lastOutput = "";

    public static void main(String[] args) throws Exception {
        if (!"true".equals(System.getenv("CS166_TEST_DATABASE"))) {
            throw new IllegalArgumentException("Run scripts/test_phase2.py; these checks need a disposable test database.");
        }
        if (args.length != 3) {
            throw new IllegalArgumentException("Usage: IntegrationTest <dbname> <port> <user>");
        }
        String host = System.getenv("PGHOST");
        if (host == null || host.trim().isEmpty()) host = "localhost";
        String password = System.getenv("PGPASSWORD");
        if (password == null) password = "";
        boolean seedVerified = false;
        Class.forName("org.postgresql.Driver");
        try (Connection verification = DriverManager.getConnection(
                "jdbc:postgresql://" + host + ":" + args[1] + "/" + args[0], args[2], password)) {
            db = verification;
            verifySeed();
            seedVerified = true;
            app = new EmbeddedSQL(args[0], args[1], args[2]);
            try {
                try (GradeDatabase accounts = new GradeDatabase(args[0], args[1], args[2])) {
                    accounts.bootstrapStaff("terminal_test", "Terminal-Test-2026".toCharArray());
                }
                app.loginStaff("terminal_test", "Terminal-Test-2026".toCharArray());
                reports();
                insertRecords();
                searches();
                updateRecords();
                invalidRecords();
                transactionRollback();
                deleteRecords();
                eofHandling();
            } finally {
                if (seedVerified) cleanupFixtures();
                if (app != null) app.cleanup();
                execute("DELETE FROM app_account WHERE username = ?", "terminal_test");
            }
            verifySeed();
        }
        System.out.println("Integration checks passed: " + passed);
    }

    private static void verifySeed() throws Exception {
        String[] tables = {"professor", "course", "department", "worksin", "student", "teach", "assignment", "enroll", "assign"};
        int[] counts = {3, 3, 2, 4, 6, 5, 11, 12, 17};
        for (int i = 0; i < tables.length; i++) {
            // Table names are this fixed test-owned list, never user input.
            equal(Integer.toString(counts[i]), value("SELECT COUNT(*) FROM " + tables[i]),
                    "Use a fresh database with the supplied sample data: " + tables[i]);
        }
        equal("0", value("SELECT COUNT(*) FROM professor WHERE pid >= 9000"), "Test IDs must be unused");
    }

    private static void reports() throws Exception {
        test("assignment average is scoped to a section and term", () -> {
            String out = menu(1, "1", "1001", "1", "2026-Fall", "1");
            success(out);
            numericRow(out, "60");
            String past = menu(1, "1", "1001", "1", "2026-Spring", "1");
            success(past);
            numericRow(past, "83.33");
        });
        test("current grade uses only graded assignment weight", () -> {
            String out = menu(2, "1", "1001", "1", "2026-Fall", "101");
            success(out);
            numericColumn(out, "current_grade", "86");
        });
        test("current grade preserves zero and unknown", () -> {
            String zero = menu(2, "1", "1001", "1", "2026-Fall", "103");
            success(zero);
            numericColumn(zero, "current_grade", "0");
            String unknown = menu(2, "1", "1001", "1", "2026-Fall", "106");
            success(unknown);
            require(unknown.contains("(none)") || unknown.toLowerCase().contains("null") || unknown.toLowerCase().contains("ungraded")
                    || unknown.toLowerCase().contains("unknown"), "No recorded grades must remain unknown");
        });
        test("remaining units uses every enrollment for each student", () -> {
            String[] expected = {"164", "168", "172", "172", "176", "176"};
            for (int i = 0; i < expected.length; i++) {
                String out = menu(3, Integer.toString(101 + i));
                success(out);
                numericColumn(out, "remaining_units", expected[i]);
            }
            try {
                execute("INSERT INTO student VALUES (?, ?, ?, ?)", 9098, "Units Test", 10, 1);
                numericColumn(menu(3, "9098"), "remaining_units", "1");
                execute("INSERT INTO enroll VALUES (?, ?, ?, ?, ?)", 1, 1001, 1, "2026-Fall", 9098);
                numericColumn(menu(3, "9098"), "remaining_units", "0");
                execute("DELETE FROM enroll WHERE sid = ?", 9098);
                numericColumn(menu(3, "9098"), "remaining_units", "1");
            } finally {
                execute("DELETE FROM enroll WHERE sid = ?", 9098);
                execute("DELETE FROM student WHERE sid = ?", 9098);
            }
        });
        test("all-department-courses report selects the expected students", () -> {
            String out = menu(4);
            success(out);
            require(rowStarts(out, "101") && rowStarts(out, "102") && rowStarts(out, "105"), "Expected students 101, 102, and 105");
            require(!rowStarts(out, "103") && !rowStarts(out, "104") && !rowStarts(out, "106"), "Students missing department courses must be excluded");
        });
        test("assignment ranking executes and orders grades descending", () -> {
            String out = menu(5, "1", "1001", "1", "2026-Fall", "1");
            success(out);
            int high = rowPosition(out, "102"), middle = rowPosition(out, "101"), low = rowPosition(out, "103");
            require(high >= 0 && high < middle && middle < low, "Expected grade order: 102, 101, 103");
        });
        test("unsubmitted work includes assignments without result rows", () -> {
            String out = menu(6, "106");
            success(out);
            rowCount(out, 3);
        });
        test("report input rejects numeric SQL injection", () -> {
            error(menu(6, "106 OR 1=1"));
            equal("6", value("SELECT COUNT(*) FROM student"), "Student data remains intact");
        });
    }

    private static void insertRecords() throws Exception {
        test("insert professor with an apostrophe", () -> {
            success(menu(0, "1", "9001", "O'Connor"));
            equal("O'Connor", value("SELECT name FROM professor WHERE pid=?", 9001), "Apostrophe stored literally");
        });
        test("insert SQL-looking professor name as literal text", () -> {
            String name = "x'); DROP TABLE professor; --";
            success(menu(0, "1", "9002", name));
            equal(name, value("SELECT name FROM professor WHERE pid=?", 9002), "SQL-looking name stored literally");
            equal("5", value("SELECT COUNT(*) FROM professor"), "Professor table remains intact");
        });
        test("insert course", () -> {
            success(menu(0, "2", "9001", "901", "4"));
            equal("4", value("SELECT unit FROM course WHERE cid=?", 9001), "Course inserted");
        });
        test("department and manager membership insert together", () -> {
            success(menu(0, "3", "9001", "Lab O'Connor", "9001"));
            equal("9001", value("SELECT manageby FROM department WHERE did=?", 9001), "Manager inserted");
            equal("1", value("SELECT COUNT(*) FROM worksin WHERE pid=? AND did=?", 9001, 9001), "Manager membership inserted");
        });
        test("insert a second department membership", () -> {
            success(menu(0, "4", "9002", "9001"));
            equal("1", value("SELECT COUNT(*) FROM worksin WHERE pid=? AND did=?", 9002, 9001), "Membership inserted");
        });
        test("insert students", () -> {
            success(menu(0, "5", "9001", "Test Student", "9001", "180"));
            success(menu(0, "5", "9002", "No Work", "9001", "180"));
            equal("2", value("SELECT COUNT(*) FROM student WHERE sid IN (?,?)", 9001, 9002), "Students inserted");
        });
        test("insert section", () -> {
            success(menu(0, "6", "9001", "9001", "1", "2026-Fall", "9001"));
            equal("1", value("SELECT COUNT(*) FROM teach WHERE pid=? AND cid=?", 9001, 9001), "Section inserted");
        });
        test("insert assignment before enrollment", () -> {
            success(menu(0, "7", "9001", "9001", "1", "2026-Fall", "1", "40", "2026-12-01"));
            equal("0", value("SELECT COUNT(*) FROM assign WHERE pid=?", 9001), "No student result exists yet");
        });
        test("enrollment creates its existing assignment result", () -> {
            success(menu(0, "8", "9001", "9001", "1", "2026-Fall", "9001"));
            equal("1", value("SELECT COUNT(*) FROM assign WHERE pid=? AND sid=?", 9001, 9001), "Result placeholder inserted");
        });
        test("new assignment creates results for enrolled students", () -> {
            success(menu(0, "7", "9001", "9001", "1", "2026-Fall", "2", "60", ""));
            equal(null, value("SELECT duedate FROM assignment WHERE pid=? AND id=?", 9001, 2), "Blank due date becomes NULL");
            equal("2", value("SELECT COUNT(*) FROM assign WHERE pid=? AND sid=?", 9001, 9001), "Second result inserted");
            success(menu(0, "8", "9001", "9001", "1", "2026-Fall", "9002"));
            equal("2", value("SELECT COUNT(*) FROM assign WHERE pid=? AND sid=?", 9001, 9002), "New student receives both assignments");
        });
        test("same section number can be used in another term", () -> {
            success(menu(0, "6", "9001", "9001", "1", "2027-Winter", "9001"));
            equal("2", value("SELECT COUNT(*) FROM teach WHERE pid=? AND cid=? AND sectionnumber=?", 9001, 9001, 1), "Separate term retained");
        });
    }

    private static void searches() throws Exception {
        test("professor section search does not fall through", () -> {
            String out = menu(9, "1", "9001", "1");
            success(out);
            require(out.contains("2026-Fall") && out.contains("2027-Winter"), "Professor sections returned");
        });
        test("professor department search joins memberships correctly", () -> {
            String out = menu(9, "1", "9001", "2");
            success(out);
            require(out.contains("Lab O'Connor") && !out.contains("Computer Science"), "Only member department returned");
        });
        test("course offering search uses term", () -> {
            String out = menu(9, "2", "9001", "2027-Winter");
            success(out);
            require(out.contains("2027-Winter") && !out.contains("2026-Fall"), "Only selected term returned");
        });
        test("department staff and manager searches are distinct", () -> {
            String staff = menu(9, "3", "9001", "1");
            success(staff);
            require(rowStarts(staff, "9001") && rowStarts(staff, "9002"), "Both department staff returned");
            String manager = menu(9, "3", "9001", "2");
            success(manager);
            require(rowStarts(manager, "9001") && !rowStarts(manager, "9002"), "Only department manager returned");
        });
        test("student enrollment search", () -> {
            String out = menu(9, "4", "9001");
            success(out);
            require(out.contains("2026-Fall"), "Student enrollment returned");
        });
        test("all-assignment search includes past due work", () -> {
            String out = menu(9, "5", "1", "1001", "1", "2026-Fall", "1");
            success(out);
            require(out.contains("2026-10-15"), "Past assignment is not hidden by ongoing filter");
            rowCount(out, 3);
        });
        test("ongoing assignment search", () -> {
            java.sql.Date future = java.sql.Date.valueOf(java.time.LocalDate.now().plusDays(7));
            java.sql.Date past = java.sql.Date.valueOf(java.time.LocalDate.now().minusDays(7));
            try {
                execute("UPDATE assignment SET duedate=? WHERE pid=? AND id=?", future, 9001, 1);
                String unknownDate = menu(9, "5", "9001", "9001", "1", "2026-Fall", "2");
                success(unknownDate);
                rowCount(unknownDate, 1);
                require(unknownDate.contains(future.toString()), "Future assignment is included; unknown due date is excluded");
                execute("UPDATE assignment SET duedate=? WHERE pid=? AND id=?", past, 9001, 2);
                String pastDate = menu(9, "5", "9001", "9001", "1", "2026-Fall", "2");
                success(pastDate);
                rowCount(pastDate, 1);
                require(!pastDate.contains(past.toString()), "Past assignments are excluded");
            } finally {
                execute("UPDATE assignment SET duedate=? WHERE pid=? AND id=?", java.sql.Date.valueOf("2026-12-01"), 9001, 1);
                execute("UPDATE assignment SET duedate=? WHERE pid=? AND id=?", null, 9001, 2);
            }
        });
        test("section roster search", () -> {
            String out = menu(9, "6", "9001", "9001", "1", "2026-Fall");
            success(out);
            require(rowStarts(out, "9001") && rowStarts(out, "9002"), "Both enrolled students returned");
        });
        test("submitted but ungraded search", () -> {
            String out = menu(9, "7", "1", "1001", "1", "2026-Fall");
            success(out);
            require(rowStarts(out, "104"), "Submitted ungraded student104 returned");
        });
        test("missing record search stays empty", () -> {
            String out = menu(9, "4", "99999");
            require(!rowStarts(out, "101"), "Missing student must not return another student's data");
        });
    }

    private static void updateRecords() throws Exception {
        test("update professor with SQL-looking name", () -> {
            String name = "Safe'); DELETE FROM student; --";
            success(menu(7, "1", "9002", name));
            equal(name, value("SELECT name FROM professor WHERE pid=?", 9002), "Updated name is literal text");
            equal("8", value("SELECT COUNT(*) FROM student"), "Student table remains intact");
        });
        test("update course", () -> {
            success(menu(7, "2", "9001", "902", "5"));
            equal("902", value("SELECT coursenumber FROM course WHERE cid=?", 9001), "Course number updated");
            equal("5", value("SELECT unit FROM course WHERE cid=?", 9001), "Course units updated");
        });
        test("update department manager to an existing member", () -> {
            success(menu(7, "3", "9001", "Updated Lab", "9002"));
            equal("9002", value("SELECT manageby FROM department WHERE did=?", 9001), "Manager updated");
        });
        test("update student", () -> {
            success(menu(7, "4", "9002", "Student O'Connor", "9001", "176"));
            equal("Student O'Connor", value("SELECT name FROM student WHERE sid=?", 9002), "Student name updated");
            equal("176", value("SELECT unitrequirement FROM student WHERE sid=?", 9002), "Individual requirement updated");
        });
        test("update section department", () -> {
            success(menu(7, "5", "9001", "9001", "1", "2026-Fall", "9001"));
            equal("9001", value("SELECT dept FROM teach WHERE pid=? AND term=?", 9001, "2026-Fall"), "Section department retained");
        });
        test("update assignment with blank optional date", () -> {
            success(menu(7, "6", "9001", "9001", "1", "2026-Fall", "1", "40", ""));
            equal(null, value("SELECT duedate FROM assignment WHERE pid=? AND term=? AND id=?", 9001, "2026-Fall", 1), "Due date cleared");
        });
        test("record decimal grade and submission date", () -> {
            success(menu(7, "7", "9001", "9001", "1", "2026-Fall", "1", "9001", "80.5", "2026-12-01"));
            decimal("80.5", value("SELECT grade FROM assign WHERE pid=? AND term=? AND id=? AND sid=?", 9001, "2026-Fall", 1, 9001), "Decimal grade retained");
        });
        test("blank grade is NULL and zero is a recorded grade", () -> {
            success(menu(7, "7", "9001", "9001", "1", "2026-Fall", "1", "9001", "", ""));
            equal(null, value("SELECT grade FROM assign WHERE pid=? AND term=? AND id=? AND sid=?", 9001, "2026-Fall", 1, 9001), "Blank grade cleared");
            success(menu(7, "7", "9001", "9001", "1", "2026-Fall", "1", "9001", "0", "2026-12-01"));
            decimal("0", value("SELECT grade FROM assign WHERE pid=? AND term=? AND id=? AND sid=?", 9001, "2026-Fall", 1, 9001), "Zero grade retained");
        });
        test("record a grade when an enrolled student has no result row yet", () -> {
            try {
                success(menu(7, "7", "1", "1001", "1", "2026-Fall", "1", "106", "25", "2026-11-30"));
                decimal("25", value("SELECT grade FROM assign WHERE pid=? AND cid=? AND sectionnumber=? AND term=? AND id=? AND sid=?",
                        1, 1001, 1, "2026-Fall", 1, 106), "Missing result row created for an existing enrollment");
            } finally {
                execute("DELETE FROM assign WHERE pid=1 AND cid=1001 AND sectionnumber=1 AND term='2026-Fall' AND id=1 AND sid=106");
            }
        });
    }

    private static void invalidRecords() throws Exception {
        test("duplicate record does not overwrite existing data", () -> {
            error(menu(0, "1", "9001", "Duplicate"));
            equal("O'Connor", value("SELECT name FROM professor WHERE pid=?", 9001), "Existing name unchanged");
        });
        test("blank name and malformed IDs are rejected", () -> {
            error(menu(0, "1", "9004", "   "));
            error(menu(0, "1", "not-a-number", "Invalid"));
            error(menu(0, "1", "-1", "Invalid"));
            error(menu(0, "1", "", "Invalid"));
            equal("0", value("SELECT COUNT(*) FROM professor WHERE pid=?", 9004), "No invalid record inserted");
        });
        test("invalid units and requirements are rejected", () -> {
            error(menu(0, "2", "9004", "904", "0"));
            error(menu(0, "5", "9004", "Invalid", "9001", "301"));
            equal("0", value("SELECT COUNT(*) FROM course WHERE cid=?", 9004), "No invalid course inserted");
            equal("0", value("SELECT COUNT(*) FROM student WHERE sid=?", 9004), "No invalid student inserted");
        });
        test("missing foreign key is reported without a partial row", () -> {
            error(menu(0, "5", "9004", "Missing Department", "99999", "180"));
            equal("0", value("SELECT COUNT(*) FROM student WHERE sid=?", 9004), "Missing department prevented insert");
        });
        test("invalid dates and weights are rejected", () -> {
            error(menu(0, "7", "9001", "9001", "1", "2026-Fall", "4", "10", "2026-02-30"));
            error(menu(0, "7", "9001", "9001", "1", "2026-Fall", "4", "101", ""));
            error(menu(0, "7", "9001", "9001", "1", "2026-Fall", "4", "0", ""));
            equal("0", value("SELECT COUNT(*) FROM assignment WHERE pid=? AND id=?", 9001, 4), "No invalid assignment inserted");
        });
        test("invalid term cannot broaden a search", () -> {
            String out = menu(9, "2", "9001", "2026-Fall' OR '1'='1");
            error(out);
            require(!out.contains("2027-Winter"), "Injected term cannot retrieve other rows");
        });
        test("duplicate enrollment leaves its results unchanged", () -> {
            error(menu(0, "8", "9001", "9001", "1", "2026-Fall", "9001"));
            equal("2", value("SELECT COUNT(*) FROM assign WHERE pid=? AND term=? AND sid=?", 9001, "2026-Fall", 9001), "No duplicate results");
        });
        test("invalid grade leaves the previous zero intact", () -> {
            error(menu(7, "7", "9001", "9001", "1", "2026-Fall", "1", "9001", "101", ""));
            error(menu(7, "7", "9001", "9001", "1", "2026-Fall", "1", "9001", "-1", ""));
            decimal("0", value("SELECT grade FROM assign WHERE pid=? AND term=? AND id=? AND sid=?", 9001, "2026-Fall", 1, 9001), "Invalid grade update rolled back");
        });
        test("missing update target stays missing", () -> {
            error(menu(7, "1", "99999", "Missing"));
            equal("0", value("SELECT COUNT(*) FROM professor WHERE pid=?", 99999), "No missing target created");
        });
        test("referenced parents and manager membership cannot be deleted", () -> {
            error(menu(8, "1", "9001"));
            error(menu(8, "2", "9001"));
            error(menu(8, "3", "9001"));
            error(menu(8, "4", "9002", "9001"));
            error(menu(8, "5", "9001"));
            error(menu(8, "6", "9001", "9001", "1", "2026-Fall"));
            error(menu(8, "7", "9001", "9001", "1", "2026-Fall", "1"));
            error(menu(8, "8", "9001", "9001", "1", "2026-Fall", "9001"));
            equal("2", value("SELECT COUNT(*) FROM teach WHERE pid=?", 9001), "Referenced sections remain");
        });
        test("invalid menu choice is handled", () -> error(menu(0, "99")));
    }

    private static void transactionRollback() throws Exception {
        test("assignment insertion rolls back parent and all results on child failure", () -> {
            installFailureTrigger();
            try {
                error(menu(0, "7", "9001", "9001", "1", "2026-Fall", "99", "10", ""));
                equal("0", value("SELECT COUNT(*) FROM assignment WHERE pid=? AND id=?", 9001, 99), "Parent assignment rolled back");
                equal("0", value("SELECT COUNT(*) FROM assign WHERE pid=? AND id=?", 9001, 99), "All generated results rolled back");
            } finally { removeFailureTrigger(); }
        });
        test("enrollment insertion rolls back parent and all results on child failure", () -> {
            success(menu(0, "5", "9003", "Rollback Student", "9001", "180"));
            installFailureTrigger();
            try {
                error(menu(0, "8", "9001", "9001", "1", "2026-Fall", "9003"));
                equal("0", value("SELECT COUNT(*) FROM enroll WHERE pid=? AND sid=?", 9001, 9003), "Enrollment rolled back");
                equal("0", value("SELECT COUNT(*) FROM assign WHERE pid=? AND sid=?", 9001, 9003), "Generated results rolled back");
            } finally { removeFailureTrigger(); }
        });
    }

    private static void deleteRecords() throws Exception {
        test("delete individual assignment result using a term parameter", () -> {
            success(menu(8, "9", "9001", "9001", "1", "2026-Fall", "1", "9001"));
            equal("0", value("SELECT COUNT(*) FROM assign WHERE pid=? AND term=? AND id=? AND sid=?", 9001, "2026-Fall", 1, 9001), "Result deleted");
        });
        test("delete assignment after dependent results are removed", () -> {
            success(menu(8, "9", "9001", "9001", "1", "2026-Fall", "1", "9002"));
            success(menu(8, "7", "9001", "9001", "1", "2026-Fall", "1"));
            equal("0", value("SELECT COUNT(*) FROM assignment WHERE pid=? AND term=? AND id=?", 9001, "2026-Fall", 1), "Assignment deleted");
        });
        test("delete enrollments and then an unused section", () -> {
            for (String sid : new String[]{"9001", "9002"}) {
                success(menu(8, "9", "9001", "9001", "1", "2026-Fall", "2", sid));
                success(menu(8, "8", "9001", "9001", "1", "2026-Fall", sid));
            }
            success(menu(8, "7", "9001", "9001", "1", "2026-Fall", "2"));
            success(menu(8, "6", "9001", "9001", "1", "2026-Fall"));
            success(menu(8, "6", "9001", "9001", "1", "2027-Winter"));
            equal("0", value("SELECT COUNT(*) FROM teach WHERE pid=?", 9001), "Both sections deleted");
        });
        test("delete unreferenced students and course", () -> {
            for (String sid : new String[]{"9001", "9002", "9003"}) success(menu(8, "5", sid));
            success(menu(8, "2", "9001"));
            equal("0", value("SELECT COUNT(*) FROM student WHERE sid>=?", 9000), "Test students deleted");
        });
        test("delete non-manager membership with did", () -> {
            success(menu(8, "4", "9001", "9001"));
            equal("0", value("SELECT COUNT(*) FROM worksin WHERE pid=? AND did=?", 9001, 9001), "Membership deleted with did column");
        });
        test("delete otherwise unused department and its manager membership", () -> {
            success(menu(8, "3", "9001"));
            equal("0", value("SELECT COUNT(*) FROM department WHERE did=?", 9001), "Department deleted");
            equal("0", value("SELECT COUNT(*) FROM worksin WHERE did=?", 9001), "Manager membership deleted");
            success(menu(8, "1", "9001"));
            success(menu(8, "1", "9002"));
        });
        test("deleting a missing record is reported", () -> error(menu(8, "1", "99999")));
    }

    private static void eofHandling() throws Exception {
        test("EOF aborts an unfinished operation without mutation", () -> {
            String out = menu(0);
            require(!out.contains("Exception in thread"), "EOF must not print a stack trace");
            equal("3", value("SELECT COUNT(*) FROM professor"), "EOF inserted nothing");
        });
    }

    private static void installFailureTrigger() throws Exception {
        execute("CREATE FUNCTION integration_reject_result() RETURNS trigger LANGUAGE plpgsql AS $$ "
                + "BEGIN IF NEW.pid=9001 AND (NEW.id=99 OR NEW.sid=9003) THEN "
                + "RAISE EXCEPTION 'injected integration-test failure'; END IF; RETURN NEW; END $$");
        execute("CREATE TRIGGER integration_result_failure BEFORE INSERT ON assign FOR EACH ROW EXECUTE FUNCTION integration_reject_result()");
    }

    private static void removeFailureTrigger() throws Exception {
        execute("DROP TRIGGER IF EXISTS integration_result_failure ON assign");
        execute("DROP FUNCTION IF EXISTS integration_reject_result()");
    }

    private static void cleanupFixtures() throws Exception {
        removeFailureTrigger();
        db.setAutoCommit(false);
        try {
            execute("DELETE FROM assign WHERE pid>=9000 OR sid>=9000");
            execute("DELETE FROM enroll WHERE pid>=9000 OR sid>=9000");
            execute("DELETE FROM assignment WHERE pid>=9000");
            execute("DELETE FROM teach WHERE pid>=9000 OR cid>=9000");
            execute("DELETE FROM student WHERE sid>=9000");
            execute("DELETE FROM worksin WHERE pid>=9000 OR did>=9000");
            execute("DELETE FROM department WHERE did>=9000");
            execute("DELETE FROM professor WHERE pid>=9000");
            execute("DELETE FROM course WHERE cid>=9000");
            db.commit();
        } catch (Exception e) {
            db.rollback();
            throw e;
        } finally { db.setAutoCommit(true); }
    }

    private static String menu(int action, String... input) throws Exception {
        BufferedReader previousInput = EmbeddedSQL.in;
        PrintStream previousOut = System.out, previousErr = System.err;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        PrintStream stream = new PrintStream(captured, true, "UTF-8");
        EmbeddedSQL.in = new BufferedReader(new StringReader(input.length == 0 ? "" : String.join("\n", input) + "\n"));
        try {
            System.setOut(stream);
            System.setErr(stream);
            switch (action) {
                case 0: EmbeddedSQL.QueryExample(app); break;
                case 1: EmbeddedSQL.Query1(app); break;
                case 2: EmbeddedSQL.Query2(app); break;
                case 3: EmbeddedSQL.Query3(app); break;
                case 4: EmbeddedSQL.Query4(app); break;
                case 5: EmbeddedSQL.Query5(app); break;
                case 6: EmbeddedSQL.Query6(app); break;
                case 7: EmbeddedSQL.Query7(app); break;
                case 8: EmbeddedSQL.Query8(app); break;
                case 9: EmbeddedSQL.Query9(app); break;
                default: throw new AssertionError("Unknown test action");
            }
        } finally {
            System.setOut(previousOut);
            System.setErr(previousErr);
            EmbeddedSQL.in = previousInput;
            stream.close();
            lastOutput = captured.toString("UTF-8");
        }
        return lastOutput;
    }

    private static String value(String sql, Object... parameters) throws Exception {
        try (PreparedStatement statement = db.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) statement.setObject(i+1, parameters[i]);
            try (ResultSet result = statement.executeQuery()) {
                require(result.next(), "Verification query returned no row");
                return result.getString(1);
            }
        }
    }

    private static void execute(String sql, Object... parameters) throws Exception {
        try (PreparedStatement statement = db.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) statement.setObject(i + 1, parameters[i]);
            statement.executeUpdate();
        }
    }

    private static void test(String label, Check check) throws Exception {
        try {
            check.run();
            passed++;
            System.out.println("PASS: " + label);
        } catch (Exception | AssertionError e) {
            System.err.println("FAIL: " + label + "\nLast application output:\n" + lastOutput);
            throw e;
        }
    }

    private static void success(String output) {
        require(!output.toLowerCase().contains("error"), "Operation unexpectedly reported an error");
    }

    private static void error(String output) {
        require(output.toLowerCase().contains("error") || output.toLowerCase().contains("invalid")
                || output.toLowerCase().contains("not found") || output.toLowerCase().contains("cannot"),
                "Invalid operation did not report a useful error");
    }

    private static boolean rowStarts(String output, String first) {
        return rowPosition(output, first) >= 0;
    }

    private static int rowPosition(String output, String first) {
        return output.indexOf("\n" + first + "\t");
    }

    private static void numericRow(String output, String expected) {
        BigDecimal wanted = new BigDecimal(expected);
        for (String line : output.split("\\R")) {
            String first = line.split("\\t", -1)[0].trim();
            try {
                BigDecimal actual = new BigDecimal(first);
                if (actual.setScale(2, java.math.RoundingMode.HALF_UP)
                        .compareTo(wanted.setScale(2, java.math.RoundingMode.HALF_UP)) == 0) return;
            } catch (NumberFormatException ignored) { }
        }
        throw new AssertionError("Expected numeric result " + expected + "\n" + output);
    }

    private static void rowCount(String output, int count) {
        require(java.util.regex.Pattern.compile("(?i)total row\\(s\\):\\s*" + count + "(?:\\s|$)").matcher(output).find(),
                "Expected " + count + " result rows\n" + output);
    }

    private static void numericColumn(String output, String column, String expected) {
        String[] lines = output.split("\\R");
        for (int i = 0; i < lines.length - 1; i++) {
            String[] headers = lines[i].split("\\t", -1);
            for (int j = 0; j < headers.length; j++) {
                if (headers[j].trim().endsWith(column)) {
                    String[] row = lines[i + 1].split("\\t", -1);
                    require(j < row.length, "Missing result column " + column);
                    decimal(expected, row[j].trim(), "Expected " + column + "=" + expected + "\n" + output);
                    return;
                }
            }
        }
        throw new AssertionError("Missing result column " + column + "\n" + output);
    }

    private static void decimal(String expected, String actual, String message) {
        require(actual != null && new BigDecimal(expected).compareTo(new BigDecimal(actual)) == 0, message);
    }

    private static void equal(String expected, String actual, String message) {
        require(expected == null ? actual == null : expected.equals(actual), message + " (expected " + expected + ", got " + actual + ")");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
