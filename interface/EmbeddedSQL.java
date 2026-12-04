/* CS166 Grade Database - Lab 6 style terminal interface. */
import java.io.BufferedReader;
import java.io.Console;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.sql.Date;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Arrays;

public class EmbeddedSQL {
    private final GradeDatabase database;
    static BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
    private static boolean inputEnded;
    private static final String SECTION = "pid = ? AND cid = ? AND sectionnumber = ? AND term = ?";
    private static final GradeDatabase.Entity[] UPDATES = {
        GradeDatabase.Entity.PROFESSOR, GradeDatabase.Entity.COURSE, GradeDatabase.Entity.DEPARTMENT,
        GradeDatabase.Entity.STUDENT, GradeDatabase.Entity.TEACH, GradeDatabase.Entity.ASSIGNMENT, GradeDatabase.Entity.ASSIGN
    };

    public EmbeddedSQL(String dbname, String dbport, String user) throws SQLException {
        database = new GradeDatabase(dbname, dbport, user);
        inputEnded = false;
    }

    public void loginStaff(String username, char[] password) throws SQLException {
        if (!database.login(username, password).staff) {
            database.logout();
            throw new IllegalArgumentException("Staff login required for the terminal.");
        }
    }

    public void cleanup() { database.close(); }

    private static String readLine(String prompt) throws IOException {
        System.out.print(prompt);
        String value = in.readLine();
        if (value == null) {
            inputEnded = true;
            throw new EOFException();
        }
        return value.trim();
    }

    private static int choice(String prompt, int minimum, int maximum) throws IOException {
        try {
            int number = Integer.parseInt(readLine(prompt));
            if (number >= minimum && number <= maximum) return number;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException("Enter a whole number from " + minimum + " to " + maximum + ".");
    }

    private static String[] prompt(GradeDatabase.Field[] fields) throws IOException {
        String[] values = new String[fields.length];
        for (int i = 0; i < fields.length; i++) {
            GradeDatabase.Field field = fields[i];
            values[i] = readLine(field.label + (field.optional ? " (blank if unknown)" : "") + ": ");
        }
        return values;
    }

    private static Object[] key(GradeDatabase.Entity entity) throws IOException {
        GradeDatabase.Field[] fields = GradeDatabase.keyFields(entity);
        return GradeDatabase.parse(fields, prompt(fields));
    }

    private static void printRow(Object[] values) {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) System.out.print("\t");
            System.out.print(values[i] == null ? "(none)" : values[i]);
        }
        System.out.println();
    }

    private static void printRows(GradeDatabase.Rows result) {
        printRow(result.columns);
        for (Object[] row : result.rows) printRow(row);
        if (result.rows.isEmpty()) System.out.println("No matching records.");
        System.out.println("Total row(s): " + result.rows.size());
    }

    private static void reportError(Exception error) {
        if (error instanceof EOFException) System.out.println("\nInput closed.");
        else System.out.println("Error: " + GradeDatabase.errorMessage(error));
    }

    public static void Greeting() { System.out.println("\nCS166 Grade Database\n"); }

    public static int readChoice() {
        try { return choice("Please make your choice: ", 0, 10); }
        catch (EOFException error) { return 10; }
        catch (Exception error) { reportError(error); return -1; }
    }

    public static void main(String[] args) {
        if (args.length != 3) {
            System.err.println("Usage: java EmbeddedSQL <dbname> <port> <user>");
            return;
        }
        Greeting();
        EmbeddedSQL app = null;
        int status = 0;
        try {
            app = new EmbeddedSQL(args[0], args[1], args[2]);
            Console console = System.console();
            if (console == null) throw new IllegalArgumentException("Run the terminal interface in a terminal so passwords are not echoed.");
            String username = console.readLine("Staff username: ");
            if (username == null) throw new EOFException();
            char[] password = console.readPassword("Password: ");
            if (password == null) throw new EOFException();
            try { app.loginStaff(username, password); }
            finally { Arrays.fill(password, '\0'); }
            System.out.println("Connected.");
            while (!inputEnded) {
                System.out.println("\nMAIN MENU\n0. Insert new record\n1. Assignment average grade"
                    + "\n2. Student current course grade\n3. Student remaining units"
                    + "\n4. Students enrolled in every department course\n5. Assignment grades highest to lowest"
                    + "\n6. Student unsubmitted assignments\n7. Update record\n8. Delete record"
                    + "\n9. Search records\n10. Exit");
                int selected = readChoice();
                if (selected == 10) break;
                switch (selected) {
                    case 0: QueryExample(app); break;
                    case 1: Query1(app); break;
                    case 2: Query2(app); break;
                    case 3: Query3(app); break;
                    case 4: Query4(app); break;
                    case 5: Query5(app); break;
                    case 6: Query6(app); break;
                    case 7: Query7(app); break;
                    case 8: Query8(app); break;
                    case 9: Query9(app); break;
                    default: break;
                }
            }
        } catch (Exception error) {
            reportError(error);
            if (!(error instanceof EOFException)) status = 1;
        } finally { if (app != null) app.cleanup(); }
        if (status != 0) System.exit(status);
    }

    private static void change(EmbeddedSQL app, int action) {
        try {
            GradeDatabase.Entity[] entities = action == 1 ? UPDATES : GradeDatabase.Entity.values();
            int count = action == 0 ? 8 : entities.length;
            String[] labels = {"Insert", "Update", "Delete"};
            System.out.println(labels[action] + " record");
            for (int i = 0; i < count; i++) System.out.println((i + 1) + ". " + entities[i]);
            System.out.println((count + 1) + ". Exit");
            int selected = choice("Enter table choice: ", 1, count + 1);
            if (selected == count + 1) return;
            GradeDatabase.Entity entity = entities[selected - 1];
            String[] values = prompt(action == 2 ? GradeDatabase.keyFields(entity) : entity.fields);
            if (action == 0) System.out.println(app.database.insert(entity, values));
            else if (action == 1) System.out.println(app.database.update(entity, values));
            else System.out.println(app.database.delete(entity, values));
        } catch (Exception error) { reportError(error); }
    }

    private static void report(EmbeddedSQL app, GradeDatabase.Report report) {
        try { printRows(app.database.report(report, prompt(report.fields))); }
        catch (Exception error) { reportError(error); }
    }

    public static void QueryExample(EmbeddedSQL app) { change(app, 0); }
    public static void Query1(EmbeddedSQL app) { report(app, GradeDatabase.Report.AVERAGE); }
    public static void Query2(EmbeddedSQL app) { report(app, GradeDatabase.Report.CURRENT_GRADE); }
    public static void Query3(EmbeddedSQL app) { report(app, GradeDatabase.Report.REMAINING_UNITS); }
    public static void Query4(EmbeddedSQL app) { report(app, GradeDatabase.Report.ALL_DEPARTMENT_COURSES); }
    public static void Query5(EmbeddedSQL app) { report(app, GradeDatabase.Report.ASSIGNMENT_ORDER); }
    public static void Query6(EmbeddedSQL app) { report(app, GradeDatabase.Report.UNSUBMITTED); }
    public static void Query7(EmbeddedSQL app) { change(app, 1); }
    public static void Query8(EmbeddedSQL app) { change(app, 2); }

    private void search(String sql, Object... values) throws SQLException {
        printRows(database.staffRead(sql, values));
    }

    private void require(String sql, String message, Object... values) throws SQLException {
        if (database.staffRead(sql, values).rows.isEmpty()) throw new IllegalArgumentException(message);
    }

    public static void Query9(EmbeddedSQL app) {
        try {
            System.out.println("Search records\n1. professor\n2. course offerings\n3. department staff/manager"
                + "\n4. student enrollments\n5. assignments\n6. section roster\n7. submitted ungraded work\n9. Exit");
            switch (choice("Enter table choice: ", 1, 9)) {
                case 1: {
                    Object[] pid = key(GradeDatabase.Entity.PROFESSOR);
                    app.require("SELECT 1 FROM professor WHERE pid = ?", "Professor does not exist.", pid);
                    int selected = choice("1. Courses taught\n2. Departments\nChoose: ", 1, 2);
                    if (selected == 1) app.search("SELECT * FROM teach WHERE pid = ? ORDER BY term, cid, sectionnumber", pid);
                    else app.search("SELECT D.did, D.name FROM worksin W JOIN department D ON D.did = W.did WHERE W.pid = ? ORDER BY D.did", pid);
                    break;
                }
                case 2: {
                    Object cid = key(GradeDatabase.Entity.COURSE)[0];
                    GradeDatabase.Field[] term = {GradeDatabase.Entity.TEACH.fields[3]};
                    Object quarter = GradeDatabase.parse(term, prompt(term))[0];
                    app.require("SELECT 1 FROM course WHERE cid = ?", "Course does not exist.", cid);
                    app.search("SELECT * FROM teach WHERE cid = ? AND term = ? ORDER BY pid, sectionnumber", cid, quarter);
                    break;
                }
                case 3: {
                    Object[] did = key(GradeDatabase.Entity.DEPARTMENT);
                    app.require("SELECT 1 FROM department WHERE did = ?", "Department does not exist.", did);
                    int selected = choice("1. All professors\n2. Manager\nChoose: ", 1, 2);
                    if (selected == 1) app.search("SELECT P.pid, P.name FROM worksin W JOIN professor P ON P.pid = W.pid WHERE W.did = ? ORDER BY P.pid", did);
                    else app.search("SELECT P.pid, P.name FROM department D JOIN professor P ON P.pid = D.manageby WHERE D.did = ?", did);
                    break;
                }
                case 4: {
                    Object[] sid = key(GradeDatabase.Entity.STUDENT);
                    app.require("SELECT 1 FROM student WHERE sid = ?", "Student does not exist.", sid);
                    app.search("SELECT * FROM enroll WHERE sid = ? ORDER BY term, cid, pid, sectionnumber", sid);
                    break;
                }
                case 5: {
                    Object[] section = key(GradeDatabase.Entity.TEACH);
                    app.require("SELECT 1 FROM teach WHERE " + SECTION, "Section does not exist.", section);
                    int selected = choice("1. All assignments\n2. Ongoing assignments\nChoose: ", 1, 2);
                    if (selected == 1) app.search("SELECT * FROM assignment WHERE " + SECTION + " ORDER BY id", section);
                    else {
                        Object[] dated = Arrays.copyOf(section, 5);
                        dated[4] = Date.valueOf(LocalDate.now());
                        app.search("SELECT * FROM assignment WHERE " + SECTION + " AND duedate >= ? ORDER BY duedate, id", dated);
                    }
                    break;
                }
                case 6: {
                    Object[] section = key(GradeDatabase.Entity.TEACH);
                    app.require("SELECT 1 FROM teach WHERE " + SECTION, "Section does not exist.", section);
                    app.search("SELECT S.sid, S.name FROM enroll E JOIN student S ON S.sid = E.sid "
                        + "WHERE E.pid = ? AND E.cid = ? AND E.sectionnumber = ? AND E.term = ? ORDER BY S.sid", section);
                    break;
                }
                case 7: {
                    Object[] section = key(GradeDatabase.Entity.TEACH);
                    app.require("SELECT 1 FROM teach WHERE " + SECTION, "Section does not exist.", section);
                    app.search("SELECT S.sid, S.name, A.id FROM assign A JOIN student S ON S.sid = A.sid "
                        + "WHERE A.pid = ? AND A.cid = ? AND A.sectionnumber = ? AND A.term = ? "
                        + "AND A.grade IS NULL AND A.turnindate IS NOT NULL ORDER BY A.id, S.sid", section);
                    break;
                }
                case 9: return;
                default: throw new IllegalArgumentException("Choose one of the listed search options.");
            }
        } catch (Exception error) { reportError(error); }
    }
}
