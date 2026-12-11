import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.table.TableModel;
import java.awt.*;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Exercises the visible Swing application against a fresh, disposable seed database. */
public class GuiIntegrationTest {
    private interface Check { void run() throws Exception; }
    private static final int PID = 9801, DID = 9802, CID = 9803, SID = 9804;
    private static final String FALL = "2028-Fall", WINTER = "2029-Winter";
    private static final String STAFF_PASSWORD = "TestStaff#166", STUDENT_PASSWORD = "TestStudent#166";
    private static final String[] TABLES = {
        "professor", "course", "department", "worksin", "student", "teach", "assignment", "enroll", "assign"
    };
    private static final int[] COUNTS = {3, 3, 2, 4, 6, 5, 11, 12, 17};
    private static Connection db;
    private static JFrame frame;
    private static int passed, errors;
    private static String lastError = "";
    private static boolean approveDelete;

    public static void main(String[] args) throws Exception {
        if (!"true".equals(System.getenv("CS166_TEST_DATABASE"))) {
            throw new IllegalArgumentException("GUI tests require CS166_TEST_DATABASE=true and a disposable database.");
        }
        if (args.length != 3 || !"cs166_test".equals(args[0])) {
            throw new IllegalArgumentException("Usage: GuiIntegrationTest cs166_test <port> <user>");
        }
        String host = System.getenv("PGHOST");
        if (host == null || host.trim().isEmpty()) host = "localhost";
        String password = System.getenv("PGPASSWORD");
        Class.forName("org.postgresql.Driver");
        try (Connection connection = DriverManager.getConnection(
                "jdbc:postgresql://" + host + ":" + args[1] + "/" + args[0], args[2], password == null ? "" : password)) {
            db = connection;
            verifySeed();
            equal("0", value("SELECT count(*) FROM app_account"), "GUI tests need an empty account table");
            equal("0", value("SELECT count(*) FROM grading_scheme"), "GUI tests need an empty scheme table");
            try {
                setupAccounts(args);
                edt(() -> { new GradeExplorer(args[0], args[1], args[2]).start(); return null; });
                frame = edt(() -> {
                    for (Frame window : Frame.getFrames()) {
                        if ("gradeExplorer".equals(window.getName())) return (JFrame) window;
                    }
                    throw new AssertionError("Application window was not created");
                });
                waitIdle(false, errors);
                authentication();
                browse();
                backgroundSearch();
                reports();
                studentMode();
                records();
                gradingScheme();
                reopen(args);
                invalidInput();
                deleteRecords();
                verifySeed();
                failedEntitySwitch();
            } finally {
                try {
                    if (frame != null) {
                        waitIdle(false, errors);
                        edt(() -> { frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING)); return null; });
                    }
                } finally { cleanup(); }
            }
            verifySeed();
            equal("0", value("SELECT count(*) FROM app_account"), "GUI test accounts removed");
            equal("0", value("SELECT count(*) FROM grading_scheme"), "GUI test schemes removed");
        }
        System.out.println("GUI integration checks passed: " + passed);
    }

    private static void setupAccounts(String[] args) throws Exception {
        try (GradeDatabase setup = new GradeDatabase(args[0], args[1], args[2])) {
            char[] staffPassword = STAFF_PASSWORD.toCharArray(), studentPassword = STUDENT_PASSWORD.toCharArray();
            try {
                setup.bootstrapStaff("staff", staffPassword);
                setup.login("staff", staffPassword);
                setup.createStudentAccount("student101", studentPassword, 101);
            } finally {
                Arrays.fill(staffPassword, '\0');
                Arrays.fill(studentPassword, '\0');
            }
        }
    }

    private static void authentication() throws Exception {
        test("GUI login rejects a wrong password then opens the staff view", () -> {
            setField("loginUsername", "staff");
            setField("loginPassword", "WrongPassword#166");
            action("login", true, false);
            require(edt(() -> component("loginUsername", JTextField.class).isShowing()), "Failed login stays on the login screen");
            login("staff", STAFF_PASSWORD);
            require(rowCount("recordsTable") == 6, "Staff's initial student list should load");
            require(edt(() -> component("loginPassword", JPasswordField.class).getPassword().length == 0), "Password input is cleared after login");
        });
    }

    private static void login(String username, String password) throws Exception {
        setField("loginUsername", username);
        setField("loginPassword", password);
        action("login", false, false);
    }

    private static void browse() throws Exception {
        GradeDatabase.Entity[] entities = GradeDatabase.Entity.values();
        for (int i = 0; i < entities.length; i++) {
            final GradeDatabase.Entity entity = entities[i];
            final int count = COUNTS[i];
            test("browse " + entity.name().toLowerCase(), () -> {
                chooseEntity(entity);
                require(rowCount("recordsTable") == count, "Unexpected row count for " + entity);
                readOnly("recordsTable");
            });
        }
        test("search uses the entered text literally", () -> {
            chooseEntity(GradeDatabase.Entity.STUDENT);
            search("Alex");
            require(rowCount("recordsTable") == 1, "Name search should find Alex");
            equal("101", cell("recordsTable", 0, "sid"), "Search result");
            search("' OR 1=1 --");
            require(rowCount("recordsTable") == 0, "SQL-looking search text must stay literal");
            search("");
            capture("phase2-records.png");
        });
    }

    private static void reports() throws Exception {
        test("GUI assignment average is scoped to its term", () -> {
            report(GradeDatabase.Report.AVERAGE, "1", "1001", "1", "2026-Fall", "1");
            number("60", cell("reportTable", 0, "avg_grade"), "Assignment average");
            report(GradeDatabase.Report.AVERAGE, "1", "1001", "1", "2026-Spring", "1");
            number("83.33", cell("reportTable", 0, "avg_grade"), "Other term average");
        });
        test("GUI current grade is weighted and preserves zero and unknown", () -> {
            report(GradeDatabase.Report.CURRENT_GRADE, "1", "1001", "1", "2026-Fall", "101");
            number("86", cell("reportTable", 0, "current_grade"), "Current grade");
            readOnly("reportTable");
            capture("phase2-reports.png");
            report(GradeDatabase.Report.CURRENT_GRADE, "1", "1001", "1", "2026-Fall", "103");
            number("0", cell("reportTable", 0, "current_grade"), "A recorded zero");
            report(GradeDatabase.Report.CURRENT_GRADE, "1", "1001", "1", "2026-Fall", "106");
            equal(null, cell("reportTable", 0, "current_grade"), "No recorded grades stay unknown");
        });
        test("GUI remaining units uses the chosen student", () -> {
            report(GradeDatabase.Report.REMAINING_UNITS, "106");
            number("176", cell("reportTable", 0, "remaining_units"), "Ungraded enrollment counts");
            report(GradeDatabase.Report.REMAINING_UNITS, "101");
            number("164", cell("reportTable", 0, "remaining_units"), "Four enrolled offerings count");
        });
        test("GUI all-department-courses report has the expected students", () -> {
            report(GradeDatabase.Report.ALL_DEPARTMENT_COURSES);
            require(rowCount("reportTable") == 3, "Expected three matching students");
            equal("101", cell("reportTable", 0, "sid"), "First student");
            equal("102", cell("reportTable", 1, "sid"), "Second student");
            equal("105", cell("reportTable", 2, "sid"), "Third student");
        });
        test("GUI assignment ranking orders grades highest first", () -> {
            report(GradeDatabase.Report.ASSIGNMENT_ORDER, "1", "1001", "1", "2026-Fall", "1");
            require(rowCount("reportTable") == 3, "Expected three recorded grades");
            equal("102", cell("reportTable", 0, "sid"), "Highest grade");
            equal("101", cell("reportTable", 1, "sid"), "Middle grade");
            equal("103", cell("reportTable", 2, "sid"), "Zero grade");
        });
        test("GUI unsubmitted report includes missing result rows", () -> {
            report(GradeDatabase.Report.UNSUBMITTED, "106");
            require(rowCount("reportTable") == 3, "Expected all three missing assignments");
            for (int i = 0; i < 3; i++) equal(Integer.toString(i + 1), cell("reportTable", i, "id"), "Missing assignment");
        });
        test("GUI rejects malformed report input", () -> {
            setField("report.sid", "106 OR 1=1");
            action("runReport", true, false);
            require(!lastError.trim().isEmpty(), "Error dialog should explain invalid input");
            equal("6", value("SELECT count(*) FROM student"), "Students remain intact");
        });
    }

    private static void backgroundSearch() throws Exception {
        test("GUI stays responsive and disables controls during a blocked search", () -> {
            chooseEntity(GradeDatabase.Entity.STUDENT);
            setField("recordSearch", "Alex");
            int previousErrors = errors;
            db.setAutoCommit(false);
            try {
                try (PreparedStatement lock = db.prepareStatement("LOCK TABLE student IN ACCESS EXCLUSIVE MODE")) { lock.execute(); }
                SwingUtilities.invokeLater(() -> component("searchRecords", JButton.class).doClick());
                long timeout = System.currentTimeMillis() + 5000;
                boolean busy = false;
                while (!busy && System.currentTimeMillis() < timeout) {
                    FutureTask<Boolean> probe = new FutureTask<>(() -> {
                        boolean working = Boolean.TRUE.equals(frame.getRootPane().getClientProperty("busy"));
                        if (working) {
                            require(!component("searchRecords", JButton.class).isEnabled(), "Search is disabled while working");
                            require(!component("addRecord", JButton.class).isEnabled(), "Add is disabled while working");
                            require(!component("newRecord", JButton.class).isEnabled(), "Clear is disabled while working");
                            require(!component("entity", JComboBox.class).isEnabled(), "Table selection is disabled while working");
                        }
                        return working;
                    });
                    // A bounded round trip fails instead of hanging if JDBC work blocks the EDT.
                    SwingUtilities.invokeLater(probe);
                    busy = probe.get(2, TimeUnit.SECONDS);
                    if (!busy) Thread.sleep(40);
                }
                require(busy, "Search should be waiting for the held database lock");
            } finally {
                try { db.rollback(); }
                finally { db.setAutoCommit(true); }
            }
            waitIdle(false, previousErrors);
            require(rowCount("recordsTable") == 1, "Search finishes after releasing the lock");
            equal("101", cell("recordsTable", 0, "sid"), "Search result after background work");
            search("");
        });
    }

    private static void studentMode() throws Exception {
        test("GUI logout clears displayed records and report results", () -> {
            JTable oldRecords = edt(() -> component("recordsTable", JTable.class));
            JTable oldReport = edt(() -> component("reportTable", JTable.class));
            action("logout", false, false);
            require(edt(() -> component("loginUsername", JTextField.class).isShowing()), "Logout should return to the login screen");
            clearedTable(oldRecords);
            clearedTable(oldReport);
        });
        test("GUI student mode shows own courses and only the allowed reports", () -> {
            login("student101", STUDENT_PASSWORD);
            require(rowCount("studentCoursesTable") == 4, "Student101 has four own sections");
            readOnly("studentCoursesTable");
            for (int row = 0; row < 4; row++) {
                equal("1", value("SELECT count(*) FROM enroll WHERE sid=101 AND pid=? AND cid=? AND sectionnumber=? AND term=?",
                        Integer.parseInt(cell("studentCoursesTable", row, "pid")),
                        Integer.parseInt(cell("studentCoursesTable", row, "cid")),
                        Integer.parseInt(cell("studentCoursesTable", row, "sectionnumber")),
                        cell("studentCoursesTable", row, "term")), "Displayed section belongs to student101");
            }
            edt(() -> {
                JTabbedPane tabs = component("tabs", JTabbedPane.class);
                for (int i = 0; i < tabs.getTabCount(); i++) require(!"Records".equals(tabs.getTitleAt(i)), "Students cannot open the record editor");
                JComboBox reports = component("report", JComboBox.class);
                require(reports.getItemCount() == 4, "Students should have four permitted reports");
                for (int i = 0; i < reports.getItemCount(); i++) {
                    Object item = reports.getItemAt(i);
                    require(item != GradeDatabase.Report.ASSIGNMENT_ORDER && item != GradeDatabase.Report.ALL_DEPARTMENT_COURSES,
                            "Peer-identifying reports must not be offered to students");
                }
                return null;
            });
            report(GradeDatabase.Report.CURRENT_GRADE, "1", "1001", "1", "2026-Fall", "101");
            equal("101", text("report.sid"), "Student ID is filled from the session");
            require(!editable("report.sid"), "Student ID cannot be edited in the GUI");
            number("86", cell("reportTable", 0, "current_grade"), "Student's own current grade");
            capture("phase2-student.png");
            // Programmatic text changes also cannot bypass the service's ownership check.
            setField("report.sid", "102");
            action("runReport", true, false);
            setField("report.sid", "101");
        });
        test("GUI student logout clears course rows before staff logs in again", () -> {
            JTable oldCourses = edt(() -> component("studentCoursesTable", JTable.class));
            JTable oldReport = edt(() -> component("reportTable", JTable.class));
            action("logout", false, false);
            clearedTable(oldCourses);
            clearedTable(oldReport);
            login("staff", STAFF_PASSWORD);
        });
    }

    private static void clearedTable(JTable table) throws Exception {
        edt(() -> {
            require(table.getRowCount() == 0, "Logout must clear " + table.getName());
            return null;
        });
    }

    private static void records() throws Exception {
        test("GUI adds an apostrophe in a professor name", () -> {
            add(GradeDatabase.Entity.PROFESSOR, "9801", "O'Connor GUI");
            equal("O'Connor GUI", value("SELECT name FROM professor WHERE pid=?", PID), "Literal professor name");
            select("pid", "9801");
            require(!editable("record.pid"), "Selected primary key should be read-only");
            setField("record.name", "GUI Professor Revised");
            action("updateRecord", false, false);
            equal("GUI Professor Revised", value("SELECT name FROM professor WHERE pid=?", PID), "Saved professor name");
        });
        test("GUI adds and updates a course", () -> {
            add(GradeDatabase.Entity.COURSE, "9803", "333", "4");
            select("cid", "9803");
            setField("record.unit", "5");
            action("updateRecord", false, false);
            equal("5", value("SELECT unit FROM course WHERE cid=?", CID), "Course units");
        });
        test("GUI department also creates its manager membership", () -> {
            add(GradeDatabase.Entity.DEPARTMENT, "9802", "GUI Department", "9801");
            equal("1", value("SELECT count(*) FROM worksin WHERE pid=? AND did=?", PID, DID), "Manager membership");
        });
        test("GUI adds a key-only department membership", () -> {
            add(GradeDatabase.Entity.WORKSIN, "2", "9802");
            select("pid", "2", "did", "9802");
            require(!enabled("updateRecord"), "A key-only membership cannot be updated");
            require(!editable("record.pid") && !editable("record.did"), "Both membership keys stay fixed");
        });
        test("GUI adds and updates a student", () -> {
            add(GradeDatabase.Entity.STUDENT, "9804", "GUI Student", "9802", "180");
            select("sid", "9804");
            setField("record.name", "GUI Student Updated");
            action("updateRecord", false, false);
            equal("GUI Student Updated", value("SELECT name FROM student WHERE sid=?", SID), "Student update persisted");
        });
        test("GUI adds the same section in separate terms", () -> {
            add(GradeDatabase.Entity.TEACH, "9801", "9803", "1", FALL, "9802");
            add(GradeDatabase.Entity.TEACH, "9801", "9803", "1", WINTER, "9802");
            equal("2", value("SELECT count(*) FROM teach WHERE pid=? AND cid=?", PID, CID), "Both terms persisted");
        });
        test("GUI assignments accept an unknown due date", () -> {
            add(GradeDatabase.Entity.ASSIGNMENT, "9801", "9803", "1", FALL, "1", "100", "");
            add(GradeDatabase.Entity.ASSIGNMENT, "9801", "9803", "1", WINTER, "1", "100", "2029-02-01");
            equal(null, value("SELECT duedate FROM assignment WHERE pid=? AND term=?", PID, FALL), "Blank due date");
        });
        test("GUI enrollment creates unknown result placeholders", () -> {
            add(GradeDatabase.Entity.ENROLL, "9801", "9803", "1", FALL, "9804");
            add(GradeDatabase.Entity.ENROLL, "9801", "9803", "1", WINTER, "9804");
            equal("2", value("SELECT count(*) FROM assign WHERE pid=? AND sid=? AND grade IS NULL AND turnindate IS NULL", PID, SID), "Placeholder results");
            select("term", FALL, "sid", "9804");
            require(!enabled("updateRecord"), "A key-only enrollment cannot be updated");
        });
        test("GUI adds a result with blank optional fields", () -> {
            chooseEntity(GradeDatabase.Entity.ASSIGN);
            select("pid", "9801", "term", FALL, "sid", "9804");
            action("deleteRecord", false, true);
            add(GradeDatabase.Entity.ASSIGN, "9801", "9803", "1", FALL, "1", "9804", "", "");
            equal(null, value("SELECT grade FROM assign WHERE pid=? AND term=?", PID, FALL), "Blank result grade");
        });
        test("GUI sorted selection updates the full composite key", () -> {
            search("9801");
            edt(() -> {
                JTable table = component("recordsTable", JTable.class);
                int term = column(table.getModel(), "term");
                table.getRowSorter().setSortKeys(Arrays.asList(new RowSorter.SortKey(term, SortOrder.DESCENDING)));
                return null;
            });
            equal(WINTER, cell("recordsTable", 0, "term"), "The table really is sorted");
            select("term", FALL);
            equal(FALL, text("record.term"), "Editor follows the selected view row");
            require(!editable("record.term") && !editable("record.sid") && !editable("record.id"), "Composite keys stay fixed");
            setField("record.grade", "0");
            action("updateRecord", false, false);
            number("0", value("SELECT grade FROM assign WHERE pid=? AND term=?", PID, FALL), "Zero grade persisted");
            equal(null, value("SELECT grade FROM assign WHERE pid=? AND term=?", PID, WINTER), "Other term unchanged");
            select("term", FALL);
            setField("record.grade", "90.5");
            setField("record.turnindate", "2028-12-01");
            action("updateRecord", false, false);
            number("90.5", value("SELECT grade FROM assign WHERE pid=? AND term=?", PID, FALL), "Decimal grade persisted");
            equal("2028-12-01", value("SELECT turnindate FROM assign WHERE pid=? AND term=?", PID, FALL), "Submission date persisted");
        });
    }

    private static void invalidInput() throws Exception {
        test("GUI duplicate key shows an error and keeps the form", () -> {
            chooseEntity(GradeDatabase.Entity.PROFESSOR);
            fresh("9801", "Duplicate");
            action("addRecord", true, false);
            equal("9801", text("record.pid"), "Failed insert retains input");
            equal("GUI Professor Revised", value("SELECT name FROM professor WHERE pid=?", PID), "Existing row unchanged");
        });
        test("GUI rejects a missing foreign key", () -> {
            chooseEntity(GradeDatabase.Entity.STUDENT);
            fresh("9899", "Invalid Department", "999999", "180");
            action("addRecord", true, false);
            equal("0", value("SELECT count(*) FROM student WHERE sid=9899"), "No invalid student inserted");
        });
        test("GUI rejects malformed IDs and blank required names", () -> {
            chooseEntity(GradeDatabase.Entity.PROFESSOR);
            fresh("hello", "Invalid ID");
            action("addRecord", true, false);
            fresh("9899", "   ");
            action("addRecord", true, false);
            equal("0", value("SELECT count(*) FROM professor WHERE pid=9899"), "Invalid professor not inserted");
        });
        test("GUI rejects an invalid grade and calendar date", () -> {
            chooseEntity(GradeDatabase.Entity.ASSIGN);
            select("pid", "9801", "term", FALL);
            setField("record.grade", "101");
            action("updateRecord", true, false);
            setField("record.grade", "90.5");
            setField("record.turnindate", "2028-02-30");
            action("updateRecord", true, false);
            number("90.5", value("SELECT grade FROM assign WHERE pid=? AND term=?", PID, FALL), "Grade remains unchanged");
            equal("2028-12-01", value("SELECT turnindate FROM assign WHERE pid=? AND term=?", PID, FALL), "Date remains unchanged");
        });
        test("GUI prevents deleting a referenced professor", () -> {
            chooseEntity(GradeDatabase.Entity.PROFESSOR);
            select("pid", "9801");
            action("deleteRecord", true, true);
            equal("1", value("SELECT count(*) FROM professor WHERE pid=?", PID), "Referenced professor remains");
        });
    }

    private static void gradingScheme() throws Exception {
        test("GUI finalizes a100-percent scheme and requires reopening before assignment edits", () -> {
            chooseEntity(GradeDatabase.Entity.TEACH);
            select("pid", "9801", "term", FALL);
            action("finalizeScheme", false, false);
            equal("1", value("SELECT count(*) FROM grading_scheme WHERE pid=? AND term=?", PID, FALL), "Finalized scheme persisted");
            chooseEntity(GradeDatabase.Entity.ASSIGNMENT);
            select("pid", "9801", "term", FALL, "id", "1");
            setField("record.duedate", "2028-12-15");
            action("updateRecord", true, false);
            equal(null, value("SELECT duedate FROM assignment WHERE pid=? AND term=?", PID, FALL), "Finalized assignment stays unchanged");
            chooseEntity(GradeDatabase.Entity.TEACH);
            select("pid", "9801", "term", FALL);
            action("reopenScheme", false, false);
            equal("0", value("SELECT count(*) FROM grading_scheme WHERE pid=? AND term=?", PID, FALL), "Reopen clears the finalized state");
            chooseEntity(GradeDatabase.Entity.ASSIGNMENT);
            select("pid", "9801", "term", FALL, "id", "1");
            setField("record.duedate", "2028-12-15");
            action("updateRecord", false, false);
            equal("2028-12-15", value("SELECT duedate FROM assignment WHERE pid=? AND term=?", PID, FALL), "Reopened assignment can be edited");
        });
    }

    private static void reopen(String[] args) throws Exception {
        test("GUI data survives closing and reopening the application", () -> {
            waitIdle(false, errors);
            edt(() -> {
                frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING));
                require(!frame.isDisplayable(), "Old application window should close");
                new GradeExplorer(args[0], args[1], args[2]).start();
                for (Frame window : Frame.getFrames()) {
                    if (window.isDisplayable() && "gradeExplorer".equals(window.getName())) {
                        frame = (JFrame) window;
                        return null;
                    }
                }
                throw new AssertionError("Reopened application window was not created");
            });
            waitIdle(false, errors);
            login("staff", STAFF_PASSWORD);
            search("GUI Student Updated");
            require(rowCount("recordsTable") == 1, "Saved student is visible after reopening");
            equal("9804", cell("recordsTable", 0, "sid"), "Saved student ID");
            chooseEntity(GradeDatabase.Entity.ASSIGN);
            search("9801");
            select("term", FALL);
            number("90.5", text("record.grade"), "Saved grade is visible after reopening");
            equal("2028-12-01", text("record.turnindate"), "Saved submission date is visible after reopening");
        });
    }

    private static void deleteRecords() throws Exception {
        test("GUI deletes only the selected term's result", () -> {
            chooseEntity(GradeDatabase.Entity.ASSIGN);
            search("9801");
            edt(() -> {
                JTable table = component("recordsTable", JTable.class);
                table.getRowSorter().setSortKeys(Arrays.asList(new RowSorter.SortKey(column(table.getModel(), "term"), SortOrder.DESCENDING)));
                return null;
            });
            select("term", FALL);
            action("deleteRecord", false, true);
            equal("0", value("SELECT count(*) FROM assign WHERE pid=? AND term=?", PID, FALL), "Selected term deleted");
            equal("1", value("SELECT count(*) FROM assign WHERE pid=? AND term=?", PID, WINTER), "Other term remains");
            select("term", WINTER);
            action("deleteRecord", false, true);
        });
        for (GradeDatabase.Entity entity : new GradeDatabase.Entity[] {
                GradeDatabase.Entity.ASSIGNMENT, GradeDatabase.Entity.ENROLL, GradeDatabase.Entity.TEACH}) {
            test("GUI deletes both fixture " + entity.name().toLowerCase() + " rows", () -> {
                chooseEntity(entity);
                select("pid", "9801", "term", FALL);
                action("deleteRecord", false, true);
                select("pid", "9801", "term", WINTER);
                action("deleteRecord", false, true);
            });
        }
        test("GUI deletes the fixture student", () -> remove(GradeDatabase.Entity.STUDENT, "sid", "9804"));
        test("GUI deletes a department membership", () -> remove(GradeDatabase.Entity.WORKSIN, "pid", "2", "did", "9802"));
        test("GUI deletes a department and its manager membership", () -> {
            remove(GradeDatabase.Entity.DEPARTMENT, "did", "9802");
            equal("0", value("SELECT count(*) FROM worksin WHERE did=?", DID), "Manager membership removed");
        });
        test("GUI deletes the fixture course", () -> remove(GradeDatabase.Entity.COURSE, "cid", "9803"));
        test("GUI deletes the fixture professor", () -> remove(GradeDatabase.Entity.PROFESSOR, "pid", "9801"));
    }

    private static void failedEntitySwitch() throws Exception {
        test("GUI clears old rows when switching tables after a connection failure", () -> {
            chooseEntity(GradeDatabase.Entity.STUDENT);
            select("sid", "101");
            require(enabled("updateRecord"), "The starting student row must really be selected");
            String host = System.getenv("PGHOST");
            require("127.0.0.1".equals(host) || "localhost".equals(host), "Connection-failure test requires the local test server");
            equal("cs166_test", value("SELECT current_database()"), "Only the disposable test database may be used");
            String clients = " FROM pg_stat_activity WHERE datname=current_database() AND usename=current_user "
                + "AND pid<>pg_backend_pid() AND backend_type='client backend'";
            equal("1", value("SELECT count(*)" + clients), "Expected only the GUI connection besides the oracle");
            equal("PostgreSQL JDBC Driver", value("SELECT application_name" + clients), "The other client must be the GUI's JDBC connection");
            int guiPid = Integer.parseInt(value("SELECT pid" + clients));
            equal("t", value("SELECT pg_terminate_backend(pid) FROM pg_stat_activity "
                    + "WHERE pid=? AND pid<>pg_backend_pid() AND datname=current_database() "
                    + "AND usename=current_user AND application_name='PostgreSQL JDBC Driver'", guiPid),
                    "Terminate only the GUI's disposable connection");
            int previousErrors = errors;
            edt(() -> {
                component("entity", JComboBox.class).setSelectedItem(GradeDatabase.Entity.ASSIGN);
                return null;
            });
            waitIdle(true, previousErrors);
            require(!lastError.trim().isEmpty(), "Connection failure should show an error message");
            edt(() -> {
                JTable table = component("recordsTable", JTable.class);
                require(table.getRowCount() == 0 && table.getColumnCount() == 0, "Old student data must not remain under the assignment-results editor");
                require(table.getSelectedRow() == -1, "Failed table switch must clear the old selection");
                for (GradeDatabase.Field field : GradeDatabase.Entity.ASSIGN.fields) {
                    require(component("record." + field.name, JTextField.class).getText().isEmpty(), "Failed table switch must clear " + field.name);
                }
                return null;
            });
            require(!enabled("updateRecord") && !enabled("deleteRecord"), "No stale record may be edited or deleted");
        });
    }

    private static void chooseEntity(GradeDatabase.Entity entity) throws Exception {
        edt(() -> {
            component("tabs", JTabbedPane.class).setSelectedIndex(0);
            component("entity", JComboBox.class).setSelectedItem(entity);
            return null;
        });
        waitIdle(false, errors);
    }

    private static void search(String text) throws Exception {
        setField("recordSearch", text);
        action("searchRecords", false, false);
    }

    private static void add(GradeDatabase.Entity entity, String... values) throws Exception {
        chooseEntity(entity);
        fresh(values);
        action("addRecord", false, false);
    }

    private static void fresh(String... values) throws Exception {
        action("newRecord", false, false);
        edt(() -> {
            GradeDatabase.Entity entity = (GradeDatabase.Entity) component("entity", JComboBox.class).getSelectedItem();
            require(values.length == entity.fields.length, "Test provided wrong field count");
            for (int i = 0; i < values.length; i++) component("record." + entity.fields[i].name, JTextField.class).setText(values[i]);
            for (GradeDatabase.Field field : entity.fields) {
                if (field.key) require(component("record." + field.name, JTextField.class).isEditable(), "New record keys must be editable");
            }
            return null;
        });
    }

    private static void report(GradeDatabase.Report report, String... values) throws Exception {
        edt(() -> {
            component("tabs", JTabbedPane.class).setSelectedIndex(1);
            component("report", JComboBox.class).setSelectedItem(report);
            require(values.length == report.fields.length, "Test provided wrong report field count");
            for (int i = 0; i < values.length; i++) {
                JTextField input = component("report." + report.fields[i].name, JTextField.class);
                if (input.isEditable()) input.setText(values[i]);
                else equal(values[i], input.getText(), "Read-only report input comes from the session");
            }
            return null;
        });
        action("runReport", false, false);
    }

    private static void remove(GradeDatabase.Entity entity, String... keys) throws Exception {
        chooseEntity(entity);
        select(keys);
        action("deleteRecord", false, true);
    }

    private static void select(String... keys) throws Exception {
        edt(() -> {
            JTable table = component("recordsTable", JTable.class);
            for (int row = 0; row < table.getRowCount(); row++) {
                boolean matches = true;
                for (int i = 0; i < keys.length; i += 2) {
                    Object value = table.getValueAt(row, table.convertColumnIndexToView(column(table.getModel(), keys[i])));
                    if (!keys[i + 1].equals(String.valueOf(value))) matches = false;
                }
                if (matches) {
                    table.setRowSelectionInterval(row, row);
                    table.scrollRectToVisible(table.getCellRect(row, 0, true));
                    return null;
                }
            }
            throw new AssertionError("Row not found: " + Arrays.toString(keys));
        });
        if (edt(() -> component("entity", JComboBox.class).getSelectedItem() == GradeDatabase.Entity.TEACH)) {
            waitIdle(false, errors);
        }
    }

    private static void action(String name, boolean expectError, boolean confirmDelete) throws Exception {
        int previousErrors = errors;
        approveDelete = confirmDelete;
        require(enabled(name), "Button is disabled: " + name);
        // invokeLater lets this test dismiss modal dialogs without blocking on their action listener.
        SwingUtilities.invokeLater(() -> component(name, JButton.class).doClick());
        try { waitIdle(expectError, previousErrors); }
        finally { approveDelete = false; }
    }

    private static void waitIdle(boolean expectError, int previousErrors) throws Exception {
        long started = System.currentTimeMillis(), timeout = started + 20000;
        int settled = 0;
        while (System.currentTimeMillis() < timeout) {
            boolean ready = edt(() -> {
                boolean dialogOpen = false;
                for (Window window : Window.getWindows()) {
                    if (!(window instanceof JDialog) || !window.isVisible()) continue;
                    JDialog dialog = (JDialog) window;
                    dialogOpen = true;
                    if ("Delete record".equals(dialog.getTitle())) {
                        require(approveDelete, "Unexpected delete confirmation");
                        pressDialogButton(dialog, "Yes");
                    } else {
                        JOptionPane pane = findType(dialog, JOptionPane.class);
                        require(pane != null, "Unexpected dialog: " + dialog.getTitle());
                        lastError = String.valueOf(pane.getMessage());
                        errors++;
                        pressDialogButton(dialog, "OK");
                    }
                }
                return !dialogOpen && frame != null && !Boolean.TRUE.equals(frame.getRootPane().getClientProperty("busy"));
            });
            if (ready && System.currentTimeMillis() - started >= 300 && (!expectError || errors > previousErrors)) {
                if (++settled >= 3) {
                    require(expectError || errors == previousErrors, "Unexpected GUI error: " + lastError);
                    return;
                }
            } else settled = 0;
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for GUI" + (expectError ? " error dialog" : " operation") + "; last error: " + lastError);
    }

    private static void pressDialogButton(Container parent, String label) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JButton && label.equals(((JButton) child).getText())) {
                ((JButton) child).doClick();
                return;
            }
            if (child instanceof Container && findButton((Container) child, label) != null) {
                findButton((Container) child, label).doClick();
                return;
            }
        }
        throw new AssertionError("Dialog button missing: " + label);
    }

    private static JButton findButton(Container parent, String label) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JButton && label.equals(((JButton) child).getText())) return (JButton) child;
            if (child instanceof Container) {
                JButton found = findButton((Container) child, label);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static <T extends Component> T findType(Container parent, Class<T> type) {
        if (type.isInstance(parent)) return type.cast(parent);
        for (Component child : parent.getComponents()) {
            if (type.isInstance(child)) return type.cast(child);
            if (child instanceof Container) {
                T found = findType((Container) child, type);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Component find(Container parent, String name) {
        for (Component child : parent.getComponents()) {
            if (name.equals(child.getName())) return child;
            if (child instanceof Container) {
                Component found = find((Container) child, name);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static <T extends Component> T component(String name, Class<T> type) {
        Component found = find(frame, name);
        require(type.isInstance(found), "Component missing: " + name);
        return type.cast(found);
    }

    private static <T> T edt(Callable<T> work) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) return work.call();
        FutureTask<T> task = new FutureTask<>(work);
        SwingUtilities.invokeAndWait(task);
        try { return task.get(); }
        catch (java.util.concurrent.ExecutionException error) {
            Throwable cause = error.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw error;
        }
    }

    private static int column(TableModel model, String name) {
        for (int i = 0; i < model.getColumnCount(); i++) if (name.equals(model.getColumnName(i))) return i;
        throw new AssertionError("Column missing: " + name);
    }

    private static String cell(String name, int row, String column) throws Exception {
        return edt(() -> {
            JTable table = component(name, JTable.class);
            Object value = table.getValueAt(row, table.convertColumnIndexToView(column(table.getModel(), column)));
            return value == null ? null : value.toString();
        });
    }

    private static int rowCount(String name) throws Exception { return edt(() -> component(name, JTable.class).getRowCount()); }
    private static boolean editable(String name) throws Exception { return edt(() -> component(name, JTextField.class).isEditable()); }
    private static boolean enabled(String name) throws Exception { return edt(() -> component(name, JButton.class).isEnabled()); }
    private static String text(String name) throws Exception { return edt(() -> component(name, JTextField.class).getText()); }
    private static void setField(String name, String value) throws Exception {
        edt(() -> { component(name, JTextField.class).setText(value); return null; });
    }

    private static void readOnly(String name) throws Exception {
        edt(() -> {
            JTable table = component(name, JTable.class);
            for (int row = 0; row < table.getRowCount(); row++) {
                for (int col = 0; col < table.getColumnCount(); col++) require(!table.isCellEditable(row, col), "Result cells must be read-only");
            }
            if (table.getRowCount() > 0) require(!table.editCellAt(0, 0), "Double-click must not edit result cells");
            return null;
        });
    }

    private static void capture(String filename) throws Exception {
        File project = new File("sql/load.sql").isFile() ? new File(".") : new File("..");
        require(new File(project, "sql/load.sql").isFile(), "Run the GUI tests from the repository or interface directory");
        File directory = new File(project, "docs/screenshots");
        require(directory.isDirectory() || directory.mkdirs(), "Cannot create screenshots directory");
        BufferedImage image = edt(() -> {
            require(frame.isShowing(), "Capture requires the actual visible application");
            // Render the live client area; native title bars are outside Swing's paint surface.
            Container content = frame.getContentPane();
            BufferedImage captured = new BufferedImage(content.getWidth(), content.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = captured.createGraphics();
            try { content.printAll(graphics); }
            finally { graphics.dispose(); }
            return captured;
        });
        ImageIO.write(image, "png", new File(directory, filename));
        System.out.println("GUI capture saved: docs/screenshots/" + filename);
    }

    private static String value(String sql, Object... values) throws Exception {
        require(!SwingUtilities.isEventDispatchThread(), "JDBC assertions must not block the EDT");
        try (PreparedStatement statement = db.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            try (ResultSet result = statement.executeQuery()) { return result.next() ? result.getString(1) : null; }
        }
    }

    private static void verifySeed() throws Exception {
        for (int i = 0; i < TABLES.length; i++) {
            equal(Integer.toString(COUNTS[i]), value("SELECT count(*) FROM " + TABLES[i]), "Fresh seed count: " + TABLES[i]);
        }
        equal("0", value("SELECT count(*) FROM professor WHERE pid >= 9800"), "Fixture IDs must be unused");
    }

    private static void cleanup() throws Exception {
        db.setAutoCommit(false);
        try {
            String[] sql = {
                "DELETE FROM grading_scheme WHERE pid=9801", "DELETE FROM assign WHERE pid=9801", "DELETE FROM assignment WHERE pid=9801",
                "DELETE FROM enroll WHERE pid=9801", "DELETE FROM teach WHERE pid=9801",
                "DELETE FROM student WHERE sid IN (9804,9899)", "DELETE FROM worksin WHERE did=9802",
                "DELETE FROM department WHERE did=9802", "DELETE FROM course WHERE cid=9803",
                "DELETE FROM professor WHERE pid IN (9801,9899)",
                "DELETE FROM app_account WHERE username IN ('staff','student101')"
            };
            for (String statement : sql) try (PreparedStatement prepared = db.prepareStatement(statement)) { prepared.executeUpdate(); }
            db.commit();
        } catch (Exception error) { db.rollback(); throw error; }
        finally { db.setAutoCommit(true); }
    }

    private static void test(String name, Check check) throws Exception {
        check.run(); passed++;
        System.out.println("PASS: " + name);
    }

    private static void equal(String expected, String actual, String message) {
        require(expected == null ? actual == null : expected.equals(actual), message + ": expected " + expected + ", got " + actual);
    }

    private static void number(String expected, String actual, String message) {
        require(actual != null && new BigDecimal(expected).compareTo(new BigDecimal(actual)) == 0,
                message + ": expected " + expected + ", got " + actual);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
