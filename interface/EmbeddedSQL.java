/* CS166 Grade Database - Lab 6 style terminal interface. */
import java.io.BufferedReader;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Locale;

public class EmbeddedSQL {
    private final Connection _connection;
    static BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
    private static boolean inputEnded;
    private static final String SECTION = "pid = ? AND cid = ? AND sectionnumber = ? AND term = ?";

    public EmbeddedSQL(String dbname, String dbport, String user, String passwd) throws SQLException {
        String host = System.getenv("PGHOST");
        if (host == null || host.trim().isEmpty()) host = "localhost";
        String password = System.getenv("PGPASSWORD");
        if (password == null) password = passwd;
        _connection = DriverManager.getConnection("jdbc:postgresql://" + host + ":" + dbport + "/" + dbname,
                                                  user, password);
        inputEnded = false;
    }

    private PreparedStatement prepare(String sql, Object... parameters) throws SQLException {
        PreparedStatement statement = _connection.prepareStatement(sql);
        try {
            for (int i = 0; i < parameters.length; i++) {
                Object value = parameters[i];
                if (value == null) statement.setNull(i + 1, Types.NULL);
                else if (value instanceof Integer) statement.setInt(i + 1, (Integer) value);
                else if (value instanceof BigDecimal) statement.setBigDecimal(i + 1, (BigDecimal) value);
                else if (value instanceof Date) statement.setDate(i + 1, (Date) value);
                else statement.setString(i + 1, (String) value);
            }
            return statement;
        } catch (SQLException | RuntimeException error) {
            statement.close();
            throw error;
        }
    }

    public int executeUpdate(String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = prepare(sql, parameters)) {
            return statement.executeUpdate();
        }
    }

    public int executeQuery(String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = prepare(sql, parameters);
             ResultSet result = statement.executeQuery()) {
            ResultSetMetaData metadata = result.getMetaData();
            int columns = metadata.getColumnCount();
            for (int column = 1; column <= columns; column++) {
                if (column > 1) System.out.print("\t");
                System.out.print(metadata.getColumnLabel(column));
            }
            System.out.println();
            int count = 0;
            while (result.next()) {
                for (int column = 1; column <= columns; column++) {
                    if (column > 1) System.out.print("\t");
                    String value = result.getString(column);
                    System.out.print(value == null ? "(none)" : value);
                }
                System.out.println();
                count++;
            }
            if (count == 0) System.out.println("No matching records.");
            System.out.println("Total row(s): " + count);
            return count;
        }
    }

    private boolean exists(String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = prepare(sql, parameters);
             ResultSet result = statement.executeQuery()) {
            return result.next();
        }
    }

    private void require(String sql, String message, Object... parameters) throws SQLException {
        if (!exists(sql, parameters)) throw new IllegalArgumentException(message);
    }

    private interface SqlAction { void run() throws SQLException; }

    private void transaction(SqlAction action) throws SQLException {
        boolean previous = _connection.getAutoCommit();
        if (!previous) throw new SQLException("Another transaction is already active.");
        _connection.setAutoCommit(false);
        try {
            action.run();
            _connection.commit();
        } catch (SQLException | RuntimeException error) {
            try { _connection.rollback(); }
            catch (SQLException rollbackError) { error.addSuppressed(rollbackError); }
            throw error;
        } finally {
            _connection.setAutoCommit(previous);
        }
    }

    public void cleanup() {
        try { _connection.close(); }
        catch (SQLException error) { reportError(error); }
    }

    private static String readLine(String prompt) throws IOException {
        System.out.print(prompt);
        String value = in.readLine();
        if (value == null) {
            inputEnded = true;
            throw new EOFException();
        }
        return value.trim();
    }

    private static String text(String prompt) throws IOException {
        String value = readLine(prompt);
        if (value.isEmpty()) throw new IllegalArgumentException("This field cannot be blank.");
        return value;
    }

    private static int integer(String prompt, int minimum, int maximum) throws IOException {
        String value = text(prompt);
        try {
            int number = Integer.parseInt(value);
            if (number < minimum || number > maximum) throw new NumberFormatException();
            return number;
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Enter a whole number from " + minimum + " to " + maximum + ".");
        }
    }

    private static int id(String prompt) throws IOException {
        return integer(prompt, 1, Integer.MAX_VALUE);
    }

    private static String term() throws IOException {
        String value = text("Enter term (YYYY-Quarter): ");
        if (!value.matches("(?i)\\d{4}-(fall|winter|spring|summer)")) {
            throw new IllegalArgumentException("Term must use YYYY-Quarter, for example 2026-Fall.");
        }
        String quarter = value.substring(5).toLowerCase(Locale.ROOT);
        return value.substring(0, 5) + Character.toUpperCase(quarter.charAt(0)) + quarter.substring(1);
    }

    private static BigDecimal percentage(String prompt, boolean optional, boolean allowZero) throws IOException {
        String value = readLine(prompt);
        if (optional && value.isEmpty()) return null;
        try {
            BigDecimal number = new BigDecimal(value);
            if (number.compareTo(BigDecimal.ZERO) < 0 || (!allowZero && number.signum() == 0)
                    || number.compareTo(new BigDecimal("100")) > 0 || number.stripTrailingZeros().scale() > 2) {
                throw new NumberFormatException();
            }
            return number;
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Enter " + (allowZero ? "0 through 100" : "more than 0 and at most 100")
                                               + ", with at most two decimal places.");
        }
    }

    private static Date date(String prompt) throws IOException {
        String value = readLine(prompt);
        if (value.isEmpty()) return null;
        try { return Date.valueOf(LocalDate.parse(value)); }
        catch (DateTimeParseException | IllegalArgumentException error) {
            throw new IllegalArgumentException("Use a valid YYYY-MM-DD date, or leave it blank.");
        }
    }

    private static Object[] section() throws IOException {
        return new Object[] {id("Enter professor pid: "), id("Enter course cid: "),
                            id("Enter section number: "), term()};
    }

    private static Object[] append(Object[] base, Object... extra) {
        Object[] values = Arrays.copyOf(base, base.length + extra.length);
        System.arraycopy(extra, 0, values, base.length, extra.length);
        return values;
    }

    private static void changed(int rows, String action) {
        if (rows == 0) System.out.println("Error: No matching record.");
        else System.out.println("Record " + action + ".");
    }

    private static void reportError(Exception error) {
        if (error instanceof EOFException) {
            System.out.println("\nInput closed.");
        } else if (error instanceof SQLException) {
            String state = ((SQLException) error).getSQLState();
            if ("23505".equals(state)) System.out.println("Error: A record with that key or name already exists.");
            else if ("23503".equals(state)) System.out.println("Error: A related record is missing, or other records still reference this entry.");
            else if ("23502".equals(state)) System.out.println("Error: A required field is missing.");
            else if ("23514".equals(state) || "22003".equals(state)) System.out.println("Error: A value is outside the allowed range.");
            else if (state != null && state.startsWith("08")) System.out.println("Error: Cannot connect to the database, or the connection was lost. Check the server, database, port, and login.");
            else System.out.println("Error: Database operation failed. " + error.getMessage());
        } else {
            System.out.println("Error: " + error.getMessage());
        }
    }

    public static void Greeting() {
        System.out.println("\nCS166 Grade Database\n");
    }

    public static int readChoice() {
        try { return integer("Please make your choice: ", 0, 10); }
        catch (EOFException error) { return 10; }
        catch (Exception error) { reportError(error); return -1; }
    }

    public static void main(String[] args) {
        if (args.length != 3) {
            System.err.println("Usage: java EmbeddedSQL <dbname> <port> <user>");
            return;
        }
        Greeting();
        EmbeddedSQL esql = null;
        int status = 0;
        try {
            Class.forName("org.postgresql.Driver");
            esql = new EmbeddedSQL(args[0], args[1], args[2], "");
            System.out.println("Connected.");
            boolean keepGoing = true;
            while (keepGoing && !inputEnded) {
                System.out.println("\nMAIN MENU\n0. Insert new record\n1. Assignment average grade"
                    + "\n2. Student current course grade\n3. Student remaining units"
                    + "\n4. Students who took all department courses\n5. Assignment grades highest to lowest"
                    + "\n6. Student unsubmitted assignments\n7. Update record\n8. Delete record"
                    + "\n9. Search records\n10. Exit");
                switch (readChoice()) {
                    case 0: QueryExample(esql); break;
                    case 1: Query1(esql); break;
                    case 2: Query2(esql); break;
                    case 3: Query3(esql); break;
                    case 4: Query4(esql); break;
                    case 5: Query5(esql); break;
                    case 6: Query6(esql); break;
                    case 7: Query7(esql); break;
                    case 8: Query8(esql); break;
                    case 9: Query9(esql); break;
                    case 10: keepGoing = false; break;
                    default: break;
                }
            }
        } catch (Exception error) {
            reportError(error);
            status = 1;
        } finally {
            if (esql != null) esql.cleanup();
        }
        if (status != 0) System.exit(status);
    }

    public static void QueryExample(EmbeddedSQL esql) {
        try {
            System.out.println("Insert record\n1. professor\n2. course\n3. department\n4. worksin"
                + "\n5. student\n6. teach\n7. assignment\n8. enroll\n9. Exit");
            int choice = integer("Enter table choice: ", 1, 9);
            switch (choice) {
                case 1: {
                    int pid = id("Enter professor pid: ");
                    String name = text("Enter professor name: ");
                    esql.executeUpdate("INSERT INTO professor (pid, name) VALUES (?, ?)", pid, name);
                    break;
                }
                case 2: {
                    int cid = id("Enter course cid: ");
                    int number = id("Enter course number: ");
                    int units = integer("Enter course units: ", 1, 12);
                    esql.executeUpdate("INSERT INTO course (cid, coursenumber, unit) VALUES (?, ?, ?)", cid, number, units);
                    break;
                }
                case 3: {
                    int did = id("Enter department did: ");
                    String name = text("Enter department name: ");
                    int manager = id("Enter manager pid: ");
                    esql.require("SELECT 1 FROM professor WHERE pid = ?", "Manager professor does not exist.", manager);
                    if (esql.exists("SELECT 1 FROM department WHERE LOWER(name) = LOWER(?)", name)) {
                        throw new IllegalArgumentException("A department with this name already exists.");
                    }
                    esql.transaction(() -> {
                        esql.executeUpdate("INSERT INTO department (did, name, manageby) VALUES (?, ?, ?)", did, name, manager);
                        esql.executeUpdate("INSERT INTO worksin (pid, did) VALUES (?, ?)", manager, did);
                    });
                    break;
                }
                case 4: {
                    int pid = id("Enter professor pid: ");
                    int did = id("Enter department did: ");
                    esql.executeUpdate("INSERT INTO worksin (pid, did) VALUES (?, ?)", pid, did);
                    break;
                }
                case 5: {
                    int sid = id("Enter student sid: ");
                    String name = text("Enter student name: ");
                    int dept = id("Enter department did: ");
                    int requirement = integer("Enter unit requirement: ", 1, 300);
                    esql.executeUpdate("INSERT INTO student (sid, name, dept, unitrequirement) VALUES (?, ?, ?, ?)",
                                       sid, name, dept, requirement);
                    break;
                }
                case 6: {
                    Object[] key = section();
                    int dept = id("Enter department did: ");
                    esql.executeUpdate("INSERT INTO teach (pid, cid, sectionnumber, term, dept) VALUES (?, ?, ?, ?, ?)",
                                       append(key, dept));
                    break;
                }
                case 7: {
                    Object[] key = section();
                    int assignment = id("Enter assignment id: ");
                    BigDecimal weight = percentage("Enter weight: ", false, false);
                    Date due = date("Enter due date (YYYY-MM-DD, blank if unknown): ");
                    int[] assigned = {0};
                    esql.transaction(() -> {
                        esql.require("SELECT 1 FROM teach WHERE " + SECTION + " FOR UPDATE", "Section does not exist.", key);
                        esql.executeUpdate("INSERT INTO assignment (pid, cid, sectionnumber, term, id, weight, duedate) VALUES (?, ?, ?, ?, ?, ?, ?)",
                                           append(key, assignment, weight, due));
                        assigned[0] = esql.executeUpdate("INSERT INTO assign (pid, cid, sectionnumber, term, id, sid, grade, turnindate) "
                            + "SELECT pid, cid, sectionnumber, term, ?, sid, NULL, NULL FROM enroll WHERE " + SECTION,
                            assignment, key[0], key[1], key[2], key[3]);
                    });
                    System.out.println("Assigned to " + assigned[0] + " enrolled student(s).");
                    break;
                }
                case 8: {
                    Object[] key = section();
                    int sid = id("Enter student sid: ");
                    int[] assigned = {0};
                    esql.transaction(() -> {
                        esql.require("SELECT 1 FROM teach WHERE " + SECTION + " FOR UPDATE", "Section does not exist.", key);
                        esql.executeUpdate("INSERT INTO enroll (pid, cid, sectionnumber, term, sid) VALUES (?, ?, ?, ?, ?)", append(key, sid));
                        assigned[0] = esql.executeUpdate("INSERT INTO assign (pid, cid, sectionnumber, term, id, sid, grade, turnindate) "
                            + "SELECT pid, cid, sectionnumber, term, id, ?, NULL, NULL FROM assignment WHERE " + SECTION,
                            sid, key[0], key[1], key[2], key[3]);
                    });
                    System.out.println("Assigned " + assigned[0] + " assignment(s) to student " + sid + ".");
                    break;
                }
                case 9: return;
                default: return;
            }
            System.out.println("Record inserted.");
        } catch (Exception error) { reportError(error); }
    }

    public static void Query1(EmbeddedSQL esql) {
        try {
            Object[] key = section();
            int assignment = id("Enter assignment id: ");
            esql.require("SELECT 1 FROM assignment WHERE " + SECTION + " AND id = ?", "Assignment does not exist.", append(key, assignment));
            esql.executeQuery("SELECT ROUND(AVG(grade), 2) AS avg_grade FROM assign WHERE " + SECTION + " AND id = ?", append(key, assignment));
        } catch (Exception error) { reportError(error); }
    }

    public static void Query2(EmbeddedSQL esql) {
        try {
            Object[] key = section();
            int sid = id("Enter student sid: ");
            esql.require("SELECT 1 FROM enroll WHERE " + SECTION + " AND sid = ?", "Enrollment does not exist.", append(key, sid));
            esql.executeQuery("SELECT sid, current_grade, graded_weight, total_weight FROM enrollment_grades WHERE "
                             + SECTION + " AND sid = ?", append(key, sid));
        } catch (Exception error) { reportError(error); }
    }

    public static void Query3(EmbeddedSQL esql) {
        try {
            int sid = id("Enter student sid: ");
            esql.require("SELECT 1 FROM student WHERE sid = ?", "Student does not exist.", sid);
            esql.executeQuery("SELECT S.sid, S.name, GREATEST(S.unitrequirement - COALESCE(("
                + "SELECT SUM(C.unit) FROM course C WHERE C.cid IN (SELECT G.cid FROM enrollment_grades G "
                + "WHERE G.sid = S.sid AND G.final_grade >= 60)), 0), 0) AS remaining_units "
                + "FROM student S WHERE S.sid = ?", sid);
        } catch (Exception error) { reportError(error); }
    }

    public static void Query4(EmbeddedSQL esql) {
        try {
            esql.executeQuery("SELECT S.sid, S.name, D.name AS department FROM student S "
                + "JOIN department D ON D.did = S.dept WHERE NOT EXISTS ("
                + "SELECT 1 FROM teach T WHERE T.dept = S.dept AND NOT EXISTS ("
                + "SELECT 1 FROM enroll E WHERE E.sid = S.sid AND E.cid = T.cid)) ORDER BY S.sid");
        } catch (Exception error) { reportError(error); }
    }

    public static void Query5(EmbeddedSQL esql) {
        try {
            Object[] key = section();
            int assignment = id("Enter assignment id: ");
            esql.require("SELECT 1 FROM assignment WHERE " + SECTION + " AND id = ?", "Assignment does not exist.", append(key, assignment));
            esql.executeQuery("SELECT S.sid, S.name, A.grade FROM assign A JOIN student S ON S.sid = A.sid "
                + "WHERE A.pid = ? AND A.cid = ? AND A.sectionnumber = ? AND A.term = ? AND A.id = ? "
                + "ORDER BY A.grade DESC NULLS LAST, S.sid", append(key, assignment));
        } catch (Exception error) { reportError(error); }
    }

    public static void Query6(EmbeddedSQL esql) {
        try {
            int sid = id("Enter student sid: ");
            esql.require("SELECT 1 FROM student WHERE sid = ?", "Student does not exist.", sid);
            esql.executeQuery("SELECT AM.pid, AM.cid, AM.sectionnumber, AM.term, AM.id, AM.duedate "
                + "FROM enroll E JOIN assignment AM USING (pid, cid, sectionnumber, term) "
                + "LEFT JOIN assign A ON A.pid = AM.pid AND A.cid = AM.cid AND A.sectionnumber = AM.sectionnumber "
                + "AND A.term = AM.term AND A.id = AM.id AND A.sid = E.sid WHERE E.sid = ? AND A.turnindate IS NULL "
                + "ORDER BY AM.term, AM.cid, AM.sectionnumber, AM.pid, AM.id", sid);
        } catch (Exception error) { reportError(error); }
    }

    public static void Query7(EmbeddedSQL esql) {
        try {
            System.out.println("Update record\n1. professor\n2. course\n3. department\n4. student"
                + "\n5. teach\n6. assignment\n7. assign (grade/submission date)\n8. Exit");
            int choice = integer("Enter table choice: ", 1, 8);
            int rows;
            switch (choice) {
                case 1: {
                    int pid = id("Enter professor pid: ");
                    String name = text("Enter new name: ");
                    rows = esql.executeUpdate("UPDATE professor SET name = ? WHERE pid = ?", name, pid);
                    break;
                }
                case 2: {
                    int cid = id("Enter course cid: ");
                    int number = id("Enter new course number: ");
                    int units = integer("Enter new course units: ", 1, 12);
                    rows = esql.executeUpdate("UPDATE course SET coursenumber = ?, unit = ? WHERE cid = ?", number, units, cid);
                    break;
                }
                case 3: {
                    int did = id("Enter department did: ");
                    String name = text("Enter new department name: ");
                    int manager = id("Enter new manager pid: ");
                    esql.require("SELECT 1 FROM worksin WHERE pid = ? AND did = ?", "The manager must work in this department.", manager, did);
                    if (esql.exists("SELECT 1 FROM department WHERE LOWER(name) = LOWER(?) AND did <> ?", name, did)) {
                        throw new IllegalArgumentException("Another department already uses this name.");
                    }
                    rows = esql.executeUpdate("UPDATE department SET name = ?, manageby = ? WHERE did = ?", name, manager, did);
                    break;
                }
                case 4: {
                    int sid = id("Enter student sid: ");
                    String name = text("Enter new student name: ");
                    int dept = id("Enter new department did: ");
                    int requirement = integer("Enter new unit requirement: ", 1, 300);
                    rows = esql.executeUpdate("UPDATE student SET name = ?, dept = ?, unitrequirement = ? WHERE sid = ?", name, dept, requirement, sid);
                    break;
                }
                case 5: {
                    Object[] key = section();
                    int dept = id("Enter new department did: ");
                    rows = esql.executeUpdate("UPDATE teach SET dept = ? WHERE " + SECTION,
                                             dept, key[0], key[1], key[2], key[3]);
                    break;
                }
                case 6: {
                    Object[] key = section();
                    int assignment = id("Enter assignment id: ");
                    BigDecimal weight = percentage("Enter new weight: ", false, false);
                    Date due = date("Enter new due date (blank if unknown): ");
                    int[] updated = {0};
                    esql.transaction(() -> {
                        esql.require("SELECT 1 FROM teach WHERE " + SECTION + " FOR UPDATE", "Section does not exist.", key);
                        updated[0] = esql.executeUpdate("UPDATE assignment SET weight = ?, duedate = ? WHERE " + SECTION + " AND id = ?",
                                                       weight, due, key[0], key[1], key[2], key[3], assignment);
                    });
                    rows = updated[0];
                    break;
                }
                case 7: {
                    Object[] key = section();
                    int assignment = id("Enter assignment id: ");
                    int sid = id("Enter student sid: ");
                    BigDecimal grade = percentage("Enter new grade (blank if ungraded): ", true, true);
                    Date submitted = date("Enter submission date (blank if unknown): ");
                    // A valid enrollment/assignment may have no result row yet.
                    rows = esql.executeUpdate("INSERT INTO assign (pid, cid, sectionnumber, term, id, sid, grade, turnindate) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (pid, cid, sectionnumber, term, id, sid) "
                        + "DO UPDATE SET grade = EXCLUDED.grade, turnindate = EXCLUDED.turnindate",
                        append(key, assignment, sid, grade, submitted));
                    break;
                }
                case 8: return;
                default: return;
            }
            changed(rows, "updated");
        } catch (Exception error) { reportError(error); }
    }

    public static void Query8(EmbeddedSQL esql) {
        try {
            System.out.println("Delete record\n1. professor\n2. course\n3. department\n4. worksin"
                + "\n5. student\n6. teach\n7. assignment\n8. enroll\n9. assign\n10. Exit");
            int choice = integer("Enter table choice: ", 1, 10);
            int rows;
            switch (choice) {
                case 1:
                    rows = esql.executeUpdate("DELETE FROM professor WHERE pid = ?", id("Enter professor pid: "));
                    break;
                case 2:
                    rows = esql.executeUpdate("DELETE FROM course WHERE cid = ?", id("Enter course cid: "));
                    break;
                case 3: {
                    int did = id("Enter department did: ");
                    esql.transaction(() -> {
                        esql.require("SELECT 1 FROM department WHERE did = ? FOR UPDATE", "Department does not exist.", did);
                        if (esql.exists("SELECT 1 FROM student WHERE dept = ?", did)
                                || esql.exists("SELECT 1 FROM teach WHERE dept = ?", did)
                                || esql.exists("SELECT 1 FROM worksin W JOIN department D ON D.did = W.did WHERE W.did = ? AND W.pid <> D.manageby", did)) {
                            throw new IllegalArgumentException("Department still has students, teaching records, or other staff.");
                        }
                        esql.executeUpdate("DELETE FROM worksin WHERE did = ?", did);
                        esql.executeUpdate("DELETE FROM department WHERE did = ?", did);
                    });
                    rows = 1;
                    break;
                }
                case 4: {
                    int pid = id("Enter professor pid: ");
                    int did = id("Enter department did: ");
                    rows = esql.executeUpdate("DELETE FROM worksin WHERE pid = ? AND did = ?", pid, did);
                    break;
                }
                case 5:
                    rows = esql.executeUpdate("DELETE FROM student WHERE sid = ?", id("Enter student sid: "));
                    break;
                case 6:
                    rows = esql.executeUpdate("DELETE FROM teach WHERE " + SECTION, section());
                    break;
                case 7: {
                    Object[] key = section();
                    rows = esql.executeUpdate("DELETE FROM assignment WHERE " + SECTION + " AND id = ?", append(key, id("Enter assignment id: ")));
                    break;
                }
                case 8: {
                    Object[] key = section();
                    rows = esql.executeUpdate("DELETE FROM enroll WHERE " + SECTION + " AND sid = ?", append(key, id("Enter student sid: ")));
                    break;
                }
                case 9: {
                    Object[] key = section();
                    int assignment = id("Enter assignment id: ");
                    int sid = id("Enter student sid: ");
                    rows = esql.executeUpdate("DELETE FROM assign WHERE " + SECTION + " AND id = ? AND sid = ?", append(key, assignment, sid));
                    break;
                }
                case 10: return;
                default: return;
            }
            changed(rows, "deleted");
        } catch (Exception error) { reportError(error); }
    }

    public static void Query9(EmbeddedSQL esql) {
        try {
            System.out.println("Search records\n1. professor\n2. course offerings\n3. department staff/manager"
                + "\n4. student enrollments\n5. assignments\n6. section roster\n7. submitted ungraded work\n9. Exit");
            int choice = integer("Enter table choice: ", 1, 9);
            switch (choice) {
                case 1: {
                    int pid = id("Enter professor pid: ");
                    esql.require("SELECT 1 FROM professor WHERE pid = ?", "Professor does not exist.", pid);
                    int selection = integer("1. Courses taught\n2. Departments\nChoose: ", 1, 2);
                    if (selection == 1) esql.executeQuery("SELECT * FROM teach WHERE pid = ? ORDER BY term, cid, sectionnumber", pid);
                    else esql.executeQuery("SELECT D.did, D.name FROM worksin W JOIN department D ON D.did = W.did WHERE W.pid = ? ORDER BY D.did", pid);
                    break;
                }
                case 2: {
                    int cid = id("Enter course cid: ");
                    String term = term();
                    esql.require("SELECT 1 FROM course WHERE cid = ?", "Course does not exist.", cid);
                    esql.executeQuery("SELECT * FROM teach WHERE cid = ? AND term = ? ORDER BY pid, sectionnumber", cid, term);
                    break;
                }
                case 3: {
                    int did = id("Enter department did: ");
                    esql.require("SELECT 1 FROM department WHERE did = ?", "Department does not exist.", did);
                    int selection = integer("1. All professors\n2. Manager\nChoose: ", 1, 2);
                    if (selection == 1) esql.executeQuery("SELECT P.pid, P.name FROM worksin W JOIN professor P ON P.pid = W.pid WHERE W.did = ? ORDER BY P.pid", did);
                    else esql.executeQuery("SELECT P.pid, P.name FROM department D JOIN professor P ON P.pid = D.manageby WHERE D.did = ?", did);
                    break;
                }
                case 4: {
                    int sid = id("Enter student sid: ");
                    esql.require("SELECT 1 FROM student WHERE sid = ?", "Student does not exist.", sid);
                    esql.executeQuery("SELECT * FROM enroll WHERE sid = ? ORDER BY term, cid, pid, sectionnumber", sid);
                    break;
                }
                case 5: {
                    Object[] key = section();
                    esql.require("SELECT 1 FROM teach WHERE " + SECTION, "Section does not exist.", key);
                    int selection = integer("1. All assignments\n2. Ongoing assignments\nChoose: ", 1, 2);
                    if (selection == 1) esql.executeQuery("SELECT * FROM assignment WHERE " + SECTION + " ORDER BY id", key);
                    else esql.executeQuery("SELECT * FROM assignment WHERE " + SECTION + " AND duedate >= ? ORDER BY duedate, id",
                                           append(key, Date.valueOf(LocalDate.now())));
                    break;
                }
                case 6: {
                    Object[] key = section();
                    esql.require("SELECT 1 FROM teach WHERE " + SECTION, "Section does not exist.", key);
                    esql.executeQuery("SELECT S.sid, S.name FROM enroll E JOIN student S ON S.sid = E.sid "
                        + "WHERE E.pid = ? AND E.cid = ? AND E.sectionnumber = ? AND E.term = ? ORDER BY S.sid", key);
                    break;
                }
                case 7: {
                    Object[] key = section();
                    esql.require("SELECT 1 FROM teach WHERE " + SECTION, "Section does not exist.", key);
                    esql.executeQuery("SELECT S.sid, S.name, A.id FROM assign A JOIN student S ON S.sid = A.sid "
                        + "WHERE A.pid = ? AND A.cid = ? AND A.sectionnumber = ? AND A.term = ? "
                        + "AND A.grade IS NULL AND A.turnindate IS NOT NULL ORDER BY A.id, S.sid", key);
                    break;
                }
                case 9: return;
                default: throw new IllegalArgumentException("Choose one of the listed search options.");
            }
        } catch (Exception error) { reportError(error); }
    }
}
