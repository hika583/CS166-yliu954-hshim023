import java.math.BigDecimal;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** JDBC operations used by the grade database's graphical interface. */
public class GradeDatabase implements AutoCloseable {
    public enum Kind { ID, TEXT, TERM, UNITS, REQUIREMENT, WEIGHT, GRADE, DATE }

    public static final class Field {
        public final String name;
        public final String label;
        public final Kind kind;
        public final boolean key;
        public final boolean optional;

        public Field(String name, String label, Kind kind, boolean key, boolean optional) {
            this.name = name;
            this.label = label;
            this.kind = kind;
            this.key = key;
            this.optional = optional;
        }
    }

    public enum Entity {
        PROFESSOR("professor", "Professors",
            field("pid", "Professor ID", Kind.ID, true), field("name", "Name", Kind.TEXT, false)),
        COURSE("course", "Courses",
            field("cid", "Course ID", Kind.ID, true), field("coursenumber", "Course number", Kind.ID, false),
            field("unit", "Units", Kind.UNITS, false)),
        DEPARTMENT("department", "Departments",
            field("did", "Department ID", Kind.ID, true), field("name", "Name", Kind.TEXT, false),
            field("manageby", "Manager professor ID", Kind.ID, false)),
        WORKSIN("worksin", "Department memberships",
            field("pid", "Professor ID", Kind.ID, true), field("did", "Department ID", Kind.ID, true)),
        STUDENT("student", "Students",
            field("sid", "Student ID", Kind.ID, true), field("name", "Name", Kind.TEXT, false),
            field("dept", "Department ID", Kind.ID, false), field("unitrequirement", "Unit requirement", Kind.REQUIREMENT, false)),
        TEACH("teach", "Sections",
            field("pid", "Professor ID", Kind.ID, true), field("cid", "Course ID", Kind.ID, true),
            field("sectionnumber", "Section number", Kind.ID, true), field("term", "Term", Kind.TERM, true),
            field("dept", "Department ID", Kind.ID, false)),
        ASSIGNMENT("assignment", "Assignments",
            field("pid", "Professor ID", Kind.ID, true), field("cid", "Course ID", Kind.ID, true),
            field("sectionnumber", "Section number", Kind.ID, true), field("term", "Term", Kind.TERM, true),
            field("id", "Assignment ID", Kind.ID, true), field("weight", "Weight percent", Kind.WEIGHT, false),
            new Field("duedate", "Due date", Kind.DATE, false, true)),
        ENROLL("enroll", "Enrollments",
            field("pid", "Professor ID", Kind.ID, true), field("cid", "Course ID", Kind.ID, true),
            field("sectionnumber", "Section number", Kind.ID, true), field("term", "Term", Kind.TERM, true),
            field("sid", "Student ID", Kind.ID, true)),
        ASSIGN("assign", "Assignment results",
            field("pid", "Professor ID", Kind.ID, true), field("cid", "Course ID", Kind.ID, true),
            field("sectionnumber", "Section number", Kind.ID, true), field("term", "Term", Kind.TERM, true),
            field("id", "Assignment ID", Kind.ID, true), field("sid", "Student ID", Kind.ID, true),
            new Field("grade", "Grade percent", Kind.GRADE, false, true),
            new Field("turnindate", "Submission date", Kind.DATE, false, true));

        private final String table;
        private final String label;
        public final Field[] fields;
        Entity(String table, String label, Field... fields) {
            this.table = table;
            this.label = label;
            this.fields = fields;
        }
        @Override public String toString() { return label; }
    }

    public enum Report {
        AVERAGE("Assignment average grade", sectionFields(field("id", "Assignment ID", Kind.ID, false))),
        CURRENT_GRADE("Student current course grade", sectionFields(field("sid", "Student ID", Kind.ID, false))),
        REMAINING_UNITS("Student remaining units", field("sid", "Student ID", Kind.ID, false)),
        ALL_DEPARTMENT_COURSES("Students enrolled in every department course"),
        ASSIGNMENT_ORDER("Assignment grades highest to lowest", sectionFields(field("id", "Assignment ID", Kind.ID, false))),
        UNSUBMITTED("Assignments without a recorded submission", field("sid", "Student ID", Kind.ID, false));

        private final String label;
        public final Field[] fields;
        Report(String label, Field... fields) { this.label = label; this.fields = fields; }
        @Override public String toString() { return label; }
    }

    public static final class Rows {
        public final String[] columns;
        public final List<Object[]> rows;
        public Rows(String[] columns, List<Object[]> rows) { this.columns = columns; this.rows = rows; }
    }

    public static final class Session {
        public final String username;
        public final boolean staff;
        public final Integer sid;
        private Session(String username, boolean staff, Integer sid) {
            this.username = username;
            this.staff = staff;
            this.sid = sid;
        }
    }

    private static Field field(String name, String label, Kind kind, boolean key) {
        return new Field(name, label, kind, key, false);
    }

    private static Field[] sectionFields(Field extra) {
        return new Field[] {field("pid", "Professor ID", Kind.ID, false),
            field("cid", "Course ID", Kind.ID, false), field("sectionnumber", "Section number", Kind.ID, false),
            field("term", "Term", Kind.TERM, false), extra};
    }

    public static Object[] parse(Field[] fields, String[] values) {
        if (fields == null || values == null || fields.length != values.length) {
            throw new IllegalArgumentException("Provide a value for every field.");
        }
        Object[] parsed = new Object[fields.length];
        for (int i = 0; i < fields.length; i++) {
            Field field = fields[i];
            String value = values[i] == null ? "" : values[i].trim();
            if (value.isEmpty()) {
                if (field.optional) continue;
                throw new IllegalArgumentException(field.label + " cannot be blank.");
            }
            try {
                switch (field.kind) {
                    case ID: case UNITS: case REQUIREMENT: {
                        int number = Integer.parseInt(value);
                        int maximum = field.kind == Kind.UNITS ? 12 : field.kind == Kind.REQUIREMENT ? 300 : Integer.MAX_VALUE;
                        if (number < 1 || number > maximum) throw new NumberFormatException();
                        parsed[i] = number;
                        break;
                    }
                    case WEIGHT: case GRADE: {
                        BigDecimal number = new BigDecimal(value);
                        if (number.signum() < 0 || (field.kind == Kind.WEIGHT && number.signum() == 0)
                                || number.compareTo(new BigDecimal("100")) > 0 || number.stripTrailingZeros().scale() > 2) {
                            throw new NumberFormatException();
                        }
                        parsed[i] = number;
                        break;
                    }
                    case DATE:
                        if (!value.matches("\\d{4}-\\d{2}-\\d{2}")) {
                            throw new IllegalArgumentException(field.label + " must use YYYY-MM-DD.");
                        }
                        parsed[i] = Date.valueOf(LocalDate.parse(value));
                        break;
                    case TERM: {
                        if (!value.matches("(?i)\\d{4}-(fall|winter|spring|summer)")) {
                            throw new IllegalArgumentException(field.label + " must use YYYY-Quarter, for example 2026-Fall.");
                        }
                        String quarter = value.substring(5).toLowerCase(Locale.ROOT);
                        parsed[i] = value.substring(0, 5) + Character.toUpperCase(quarter.charAt(0)) + quarter.substring(1);
                        break;
                    }
                    case TEXT:
                        parsed[i] = value;
                        break;
                    default: throw new IllegalArgumentException("Unknown field type.");
                }
            } catch (NumberFormatException error) {
                String range = field.kind == Kind.UNITS ? "a whole number from 1 to 12"
                    : field.kind == Kind.REQUIREMENT ? "a whole number from 1 to 300"
                    : field.kind == Kind.ID ? "a positive whole number"
                    : field.kind == Kind.WEIGHT ? "more than 0 and at most 100, with up to two decimal places"
                    : "0 through 100, with up to two decimal places";
                throw new IllegalArgumentException(field.label + " must be " + range + ".");
            } catch (DateTimeParseException error) {
                throw new IllegalArgumentException(field.label + " must be a valid YYYY-MM-DD date.");
            }
        }
        return parsed;
    }

    private final Connection connection;
    private Session currentSession;
    private static final int PASSWORD_ITERATIONS = 120000;
    private static final String SECTION = "pid = ? AND cid = ? AND sectionnumber = ? AND term = ?";
    private static final Field[] SECTION_FIELDS = Arrays.copyOf(sectionFields(field("id", "Assignment ID", Kind.ID, false)), 4);

    public GradeDatabase(String dbname, String port, String user) throws SQLException {
        if (dbname == null || dbname.trim().isEmpty() || user == null || user.trim().isEmpty()) {
            throw new IllegalArgumentException("Database name and user are required.");
        }
        try {
            int number = Integer.parseInt(port);
            if (number < 1 || number > 65535) throw new NumberFormatException();
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Port must be a whole number from 1 to 65535.");
        }
        try { Class.forName("org.postgresql.Driver"); }
        catch (ClassNotFoundException error) { throw new SQLException("PostgreSQL JDBC driver is not on the classpath.", error); }
        String host = System.getenv("PGHOST");
        if (host == null || host.trim().isEmpty()) host = "localhost";
        String password = System.getenv("PGPASSWORD");
        connection = DriverManager.getConnection("jdbc:postgresql://" + host + ":" + port + "/" + dbname.trim(),
                                                user.trim(), password == null ? "" : password);
    }

    private PreparedStatement prepare(String sql, Object... values) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < values.length; i++) {
                Object value = values[i];
                if (value == null) statement.setNull(i + 1, Types.NULL);
                else if (value instanceof Integer) statement.setInt(i + 1, (Integer) value);
                else if (value instanceof BigDecimal) statement.setBigDecimal(i + 1, (BigDecimal) value);
                else if (value instanceof Date) statement.setDate(i + 1, (Date) value);
                else if (value instanceof byte[]) statement.setBytes(i + 1, (byte[]) value);
                else statement.setString(i + 1, (String) value);
            }
            return statement;
        } catch (SQLException | RuntimeException error) {
            statement.close();
            throw error;
        }
    }

    private Rows query(String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = prepare(sql, values); ResultSet result = statement.executeQuery()) {
            ResultSetMetaData metadata = result.getMetaData();
            String[] columns = new String[metadata.getColumnCount()];
            for (int i = 0; i < columns.length; i++) columns[i] = metadata.getColumnLabel(i + 1);
            List<Object[]> rows = new ArrayList<>();
            while (result.next()) {
                Object[] row = new Object[columns.length];
                for (int i = 0; i < row.length; i++) row[i] = result.getObject(i + 1);
                rows.add(row);
            }
            return new Rows(columns, rows);
        }
    }

    private int execute(String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = prepare(sql, values)) { return statement.executeUpdate(); }
    }

    private boolean exists(String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = prepare(sql, values); ResultSet result = statement.executeQuery()) {
            return result.next();
        }
    }

    private void require(String sql, String message, Object... values) throws SQLException {
        if (!exists(sql, values)) throw new IllegalArgumentException(message);
    }

    private interface SqlAction { void run() throws SQLException; }
    private void transaction(SqlAction action) throws SQLException {
        if (!connection.getAutoCommit()) throw new SQLException("Another transaction is already active.");
        connection.setAutoCommit(false);
        try {
            action.run();
            connection.commit();
        } catch (SQLException | RuntimeException error) {
            try { connection.rollback(); }
            catch (SQLException rollbackError) { error.addSuppressed(rollbackError); }
            throw error;
        } finally { connection.setAutoCommit(true); }
    }

    private static Object[] validate(Field[] fields, Object[] values) {
        if (values == null || values.length != fields.length) throw new IllegalArgumentException("Provide every field.");
        String[] strings = new String[values.length];
        for (int i = 0; i < values.length; i++) strings[i] = values[i] == null ? null : values[i].toString();
        return parse(fields, strings);
    }

    // Identifiers come only from Entity metadata above, never from form/search text.
    private static String names(Entity entity, boolean keysOnly) {
        List<String> names = new ArrayList<>();
        for (Field field : entity.fields) if (!keysOnly || field.key) names.add(field.name);
        return String.join(", ", names);
    }

    private static String keyWhere(Entity entity) {
        List<String> clauses = new ArrayList<>();
        for (Field field : entity.fields) if (field.key) clauses.add(field.name + " = ?");
        return String.join(" AND ", clauses);
    }

    private static Object[] keys(Entity entity, Object[] values) {
        List<Object> keys = new ArrayList<>();
        for (int i = 0; i < entity.fields.length; i++) if (entity.fields[i].key) keys.add(values[i]);
        return keys.toArray();
    }

    static Field[] keyFields(Entity entity) {
        List<Field> fields = new ArrayList<>();
        for (Field field : entity.fields) if (field.key) fields.add(field);
        return fields.toArray(new Field[0]);
    }

    private int insertRow(Entity entity, Object[] values) throws SQLException {
        String[] placeholders = new String[values.length];
        Arrays.fill(placeholders, "?");
        return execute("INSERT INTO " + entity.table + " (" + names(entity, false) + ") VALUES ("
                       + String.join(", ", placeholders) + ")", values);
    }

    private int updateRow(Entity entity, Object[] values) throws SQLException {
        List<String> assignments = new ArrayList<>();
        List<Object> parameters = new ArrayList<>();
        for (int i = 0; i < entity.fields.length; i++) {
            if (!entity.fields[i].key) {
                assignments.add(entity.fields[i].name + " = ?");
                parameters.add(values[i]);
            }
        }
        parameters.addAll(Arrays.asList(keys(entity, values)));
        return execute("UPDATE " + entity.table + " SET " + String.join(", ", assignments)
                       + " WHERE " + keyWhere(entity), parameters.toArray());
    }

    private static String changed(int rows, String action) {
        if (rows == 0) throw new IllegalArgumentException("No matching record.");
        return "Record " + action + ".";
    }

    private static String username(String value) {
        String name = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (!name.matches("[a-z0-9._-]{3,64}")) {
            throw new IllegalArgumentException("Username must be 3-64 letters, numbers, periods, underscores, or hyphens.");
        }
        return name;
    }

    private static void checkPassword(char[] password) {
        if (password == null || password.length < 8 || password.length > 256) {
            throw new IllegalArgumentException("Password must be 8-256 characters.");
        }
    }

    private static byte[] passwordHash(char[] password, byte[] salt, int iterations) {
        PBEKeySpec specification = new PBEKeySpec(password, salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(specification).getEncoded();
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Password hashing is unavailable in this Java installation.");
        } finally { specification.clearPassword(); }
    }

    public synchronized boolean hasAccounts() throws SQLException {
        return exists("SELECT 1 FROM app_account LIMIT 1");
    }

    public synchronized Session login(String name, char[] password) throws SQLException {
        currentSession = null;
        String normalized = username(name);
        if (password == null || password.length == 0 || password.length > 256) {
            throw new IllegalArgumentException("Invalid username or password.");
        }
        byte[] salt = new byte[16];
        byte[] storedHash = new byte[32];
        int iterations = PASSWORD_ITERATIONS;
        boolean found = false;
        boolean staff = false;
        Integer sid = null;
        try (PreparedStatement statement = prepare("SELECT salt, password_hash, iterations, role, sid FROM app_account WHERE username = ?", normalized);
             ResultSet result = statement.executeQuery()) {
            if (result.next()) {
                found = true;
                salt = result.getBytes("salt");
                storedHash = result.getBytes("password_hash");
                iterations = result.getInt("iterations");
                staff = "staff".equals(result.getString("role"));
                int student = result.getInt("sid");
                if (!result.wasNull()) sid = student;
            }
        }
        byte[] candidate = passwordHash(password, salt, iterations);
        boolean matches = MessageDigest.isEqual(storedHash, candidate);
        Arrays.fill(candidate, (byte) 0);
        Arrays.fill(storedHash, (byte) 0);
        if (!found || !matches) throw new IllegalArgumentException("Invalid username or password.");
        currentSession = new Session(normalized, staff, sid);
        return currentSession;
    }

    public synchronized void logout() { currentSession = null; }
    public synchronized Session session() { return currentSession; }

    private Session requireSession() {
        if (currentSession == null) throw new IllegalArgumentException("Log in first.");
        return currentSession;
    }

    private void requireStaff() {
        if (!requireSession().staff) throw new IllegalArgumentException("Staff login required.");
    }

    private void insertAccount(String name, char[] password, String role, Integer sid) throws SQLException {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        byte[] hash = passwordHash(password, salt, PASSWORD_ITERATIONS);
        try {
            execute("INSERT INTO app_account (username, salt, password_hash, iterations, role, sid) VALUES (?, ?, ?, ?, ?, ?)",
                    name, salt, hash, PASSWORD_ITERATIONS, role, sid);
        } finally { Arrays.fill(hash, (byte) 0); }
    }

    public synchronized void bootstrapStaff(String name, char[] password) throws SQLException {
        String normalized = username(name);
        checkPassword(password);
        transaction(() -> {
            execute("LOCK TABLE app_account IN EXCLUSIVE MODE");
            require("SELECT 1 FROM pg_database WHERE datname = current_database() "
                    + "AND datdba = (SELECT oid FROM pg_roles WHERE rolname = current_user)",
                    "Only the database owner can create the first staff account.");
            if (hasAccounts()) throw new IllegalArgumentException("Accounts already exist. Log in with a staff account.");
            insertAccount(normalized, password, "staff", null);
        });
    }

    public synchronized void createStudentAccount(String name, char[] password, int sid) throws SQLException {
        requireStaff();
        String normalized = username(name);
        checkPassword(password);
        if (sid < 1) throw new IllegalArgumentException("Student ID must be a positive whole number.");
        require("SELECT 1 FROM student WHERE sid = ?", "Student does not exist.", sid);
        insertAccount(normalized, password, "student", sid);
    }

    public synchronized Rows list(Entity entity, String search) throws SQLException {
        requireStaff();
        String sql = "SELECT * FROM " + entity.table;
        List<Object> values = new ArrayList<>();
        if (search != null && !search.trim().isEmpty()) {
            String pattern = "%" + search.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            List<String> clauses = new ArrayList<>();
            for (Field field : entity.fields) {
                clauses.add("CAST(" + field.name + " AS TEXT) ILIKE ? ESCAPE '!'");
                values.add(pattern);
            }
            sql += " WHERE " + String.join(" OR ", clauses);
        }
        return query(sql + " ORDER BY " + names(entity, true), values.toArray());
    }

    // Terminal searches supply fixed SQL here; form values remain bound parameters.
    synchronized Rows staffRead(String sql, Object... values) throws SQLException {
        requireStaff();
        return query(sql, values);
    }

    public synchronized String insert(Entity entity, Object[] fullValues) throws SQLException {
        requireStaff();
        Object[] values = validate(entity.fields, fullValues);
        if (entity == Entity.DEPARTMENT) {
            require("SELECT 1 FROM professor WHERE pid = ?", "Manager professor does not exist.", values[2]);
            if (exists("SELECT 1 FROM department WHERE LOWER(name) = LOWER(?)", values[1])) {
                throw new IllegalArgumentException("A department with this name already exists.");
            }
            transaction(() -> {
                insertRow(entity, values);
                execute("INSERT INTO worksin (pid, did) VALUES (?, ?)", values[2], values[0]);
            });
        } else if (entity == Entity.ASSIGNMENT || entity == Entity.ENROLL) {
            Object[] section = Arrays.copyOf(values, 4);
            transaction(() -> {
                require("SELECT 1 FROM teach WHERE " + SECTION + " FOR UPDATE", "Section does not exist.", section);
                if (entity == Entity.ASSIGNMENT) requireDraft(section);
                insertRow(entity, values);
                if (entity == Entity.ASSIGNMENT) {
                    execute("INSERT INTO assign (pid, cid, sectionnumber, term, id, sid, grade, turnindate) "
                        + "SELECT pid, cid, sectionnumber, term, ?, sid, NULL, NULL FROM enroll WHERE " + SECTION,
                        values[4], values[0], values[1], values[2], values[3]);
                } else {
                    execute("INSERT INTO assign (pid, cid, sectionnumber, term, id, sid, grade, turnindate) "
                        + "SELECT pid, cid, sectionnumber, term, id, ?, NULL, NULL FROM assignment WHERE " + SECTION,
                        values[4], values[0], values[1], values[2], values[3]);
                }
            });
        } else {
            insertRow(entity, values);
        }
        return "Record inserted.";
    }

    public synchronized String update(Entity entity, Object[] fullValues) throws SQLException {
        requireStaff();
        Object[] values = validate(entity.fields, fullValues);
        if (entity == Entity.WORKSIN || entity == Entity.ENROLL) {
            return "This table has only key fields. Delete and reinsert the record to change its keys.";
        }
        if (entity == Entity.DEPARTMENT) {
            require("SELECT 1 FROM worksin WHERE pid = ? AND did = ?", "The manager must work in this department.", values[2], values[0]);
            if (exists("SELECT 1 FROM department WHERE LOWER(name) = LOWER(?) AND did <> ?", values[1], values[0])) {
                throw new IllegalArgumentException("Another department already uses this name.");
            }
        }
        if (entity == Entity.ASSIGNMENT) {
            int[] rows = {0};
            transaction(() -> {
                require("SELECT 1 FROM teach WHERE " + SECTION + " FOR UPDATE", "Section does not exist.", Arrays.copyOf(values, 4));
                requireDraft(Arrays.copyOf(values, 4));
                rows[0] = updateRow(entity, values);
            });
            return changed(rows[0], "updated");
        }
        if (entity == Entity.ASSIGN) {
            return changed(execute("INSERT INTO assign (pid, cid, sectionnumber, term, id, sid, grade, turnindate) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (pid, cid, sectionnumber, term, id, sid) "
                + "DO UPDATE SET grade = EXCLUDED.grade, turnindate = EXCLUDED.turnindate", values), "updated");
        }
        return changed(updateRow(entity, values), "updated");
    }

    public synchronized String delete(Entity entity, Object[] fullValues) throws SQLException {
        requireStaff();
        Object[] suppliedKeys = fullValues != null && fullValues.length == entity.fields.length
            ? keys(entity, fullValues) : fullValues;
        Object[] values = validate(keyFields(entity), suppliedKeys);
        if (entity == Entity.DEPARTMENT) {
            Object did = values[0];
            transaction(() -> {
                require("SELECT 1 FROM department WHERE did = ? FOR UPDATE", "Department does not exist.", did);
                if (exists("SELECT 1 FROM student WHERE dept = ?", did) || exists("SELECT 1 FROM teach WHERE dept = ?", did)
                        || exists("SELECT 1 FROM worksin W JOIN department D ON D.did = W.did WHERE W.did = ? AND W.pid <> D.manageby", did)) {
                    throw new IllegalArgumentException("Department still has students, teaching records, or other staff.");
                }
                execute("DELETE FROM worksin WHERE did = ?", did);
                execute("DELETE FROM department WHERE did = ?", did);
            });
            return "Record deleted.";
        }
        if (entity == Entity.ASSIGNMENT) {
            Object[] section = Arrays.copyOf(values, 4);
            int[] rows = {0};
            transaction(() -> {
                require("SELECT 1 FROM teach WHERE " + SECTION + " FOR UPDATE", "Section does not exist.", section);
                requireDraft(section);
                rows[0] = execute("DELETE FROM assignment WHERE " + keyWhere(entity), values);
            });
            return changed(rows[0], "deleted");
        }
        return changed(execute("DELETE FROM " + entity.table + " WHERE " + keyWhere(entity), values), "deleted");
    }

    private void requireDraft(Object[] section) throws SQLException {
        if (exists("SELECT 1 FROM grading_scheme WHERE " + SECTION, section)) {
            throw new IllegalArgumentException("This grading scheme is finalized. Reopen it before editing assignments.");
        }
    }

    public synchronized String schemeStatus(Object[] sectionValues) throws SQLException {
        requireStaff();
        Object[] section = validate(SECTION_FIELDS, sectionValues);
        require("SELECT 1 FROM teach WHERE " + SECTION, "Section does not exist.", section);
        return exists("SELECT 1 FROM grading_scheme WHERE " + SECTION, section) ? "Finalized" : "Draft";
    }

    public synchronized String finalizeScheme(Object[] sectionValues) throws SQLException {
        requireStaff();
        Object[] section = validate(SECTION_FIELDS, sectionValues);
        transaction(() -> {
            require("SELECT 1 FROM teach WHERE " + SECTION + " FOR UPDATE", "Section does not exist.", section);
            requireDraft(section);
            Rows totals = query("SELECT COUNT(*), COALESCE(SUM(weight), 0) FROM assignment WHERE " + SECTION, section);
            Object[] row = totals.rows.get(0);
            if (((Number) row[0]).longValue() == 0 || ((BigDecimal) row[1]).compareTo(new BigDecimal("100")) != 0) {
                throw new IllegalArgumentException("Add at least one assignment and make the weights total exactly 100 before finalizing.");
            }
            execute("INSERT INTO grading_scheme (pid, cid, sectionnumber, term) VALUES (?, ?, ?, ?)", section);
        });
        return "Grading scheme finalized.";
    }

    public synchronized String reopenScheme(Object[] sectionValues) throws SQLException {
        requireStaff();
        Object[] section = validate(SECTION_FIELDS, sectionValues);
        transaction(() -> {
            require("SELECT 1 FROM teach WHERE " + SECTION + " FOR UPDATE", "Section does not exist.", section);
            execute("DELETE FROM grading_scheme WHERE " + SECTION, section);
        });
        return "Grading scheme reopened. Assignments can be edited.";
    }

    public synchronized Rows studentCourses() throws SQLException {
        Session loggedIn = requireSession();
        if (loggedIn.staff) throw new IllegalArgumentException("Student login required for this view.");
        return query("SELECT E.pid, E.cid, C.coursenumber, C.unit, E.sectionnumber, E.term, G.current_grade, G.final_grade "
            + "FROM enroll E JOIN course C ON C.cid = E.cid JOIN enrollment_grades G ON G.pid = E.pid "
            + "AND G.cid = E.cid AND G.sectionnumber = E.sectionnumber AND G.term = E.term AND G.sid = E.sid WHERE E.sid = ? "
            + "ORDER BY E.term, E.cid, E.sectionnumber, E.pid", loggedIn.sid);
    }

    public synchronized Rows report(Report report, Object[] fullValues) throws SQLException {
        Session loggedIn = requireSession();
        Object[] values = validate(report.fields, fullValues);
        if (!loggedIn.staff) {
            switch (report) {
                case AVERAGE:
                    Object[] enrollment = Arrays.copyOf(values, 5);
                    enrollment[4] = loggedIn.sid;
                    require("SELECT 1 FROM enroll WHERE " + SECTION + " AND sid = ?",
                            "You can only view assignment averages for your enrolled sections.", enrollment);
                    break;
                case CURRENT_GRADE:
                    if (!loggedIn.sid.equals(values[4])) throw new IllegalArgumentException("You can only view your own grades.");
                    break;
                case REMAINING_UNITS: case UNSUBMITTED:
                    if (!loggedIn.sid.equals(values[0])) throw new IllegalArgumentException("You can only view your own records.");
                    break;
                default: throw new IllegalArgumentException("Staff login required for this report.");
            }
        }
        switch (report) {
            case AVERAGE:
                require("SELECT 1 FROM assignment WHERE " + SECTION + " AND id = ?", "Assignment does not exist.", values);
                return query("SELECT ROUND(AVG(grade), 2) AS avg_grade FROM assign WHERE " + SECTION + " AND id = ?", values);
            case CURRENT_GRADE:
                require("SELECT 1 FROM enroll WHERE " + SECTION + " AND sid = ?", "Enrollment does not exist.", values);
                return query("SELECT sid, current_grade, graded_weight, total_weight FROM enrollment_grades WHERE " + SECTION + " AND sid = ?", values);
            case REMAINING_UNITS:
                require("SELECT 1 FROM student WHERE sid = ?", "Student does not exist.", values);
                return query("SELECT S.sid, S.name, GREATEST(S.unitrequirement - COALESCE(("
                    + "SELECT SUM(C.unit) FROM course C WHERE C.cid IN (SELECT G.cid FROM enrollment_grades G "
                    + "WHERE G.sid = S.sid AND G.final_grade >= 60)), 0), 0) AS remaining_units FROM student S WHERE S.sid = ?", values);
            case ALL_DEPARTMENT_COURSES:
                return query("SELECT S.sid, S.name, D.name AS department FROM student S "
                    + "JOIN department D ON D.did = S.dept WHERE NOT EXISTS (SELECT 1 FROM teach T WHERE T.dept = S.dept "
                    + "AND NOT EXISTS (SELECT 1 FROM enroll E WHERE E.sid = S.sid AND E.cid = T.cid)) ORDER BY S.sid");
            case ASSIGNMENT_ORDER:
                require("SELECT 1 FROM assignment WHERE " + SECTION + " AND id = ?", "Assignment does not exist.", values);
                return query("SELECT S.sid, S.name, A.grade FROM assign A JOIN student S ON S.sid = A.sid "
                    + "WHERE A.pid = ? AND A.cid = ? AND A.sectionnumber = ? AND A.term = ? AND A.id = ? "
                    + "ORDER BY A.grade DESC NULLS LAST, S.sid", values);
            case UNSUBMITTED:
                require("SELECT 1 FROM student WHERE sid = ?", "Student does not exist.", values);
                return query("SELECT AM.pid, AM.cid, AM.sectionnumber, AM.term, AM.id, AM.duedate "
                    + "FROM enroll E JOIN assignment AM USING (pid, cid, sectionnumber, term) "
                    + "LEFT JOIN assign A ON A.pid = AM.pid AND A.cid = AM.cid AND A.sectionnumber = AM.sectionnumber "
                    + "AND A.term = AM.term AND A.id = AM.id AND A.sid = E.sid WHERE E.sid = ? AND A.turnindate IS NULL "
                    + "ORDER BY AM.term, AM.cid, AM.sectionnumber, AM.pid, AM.id", values);
            default: throw new IllegalArgumentException("Choose one of the listed reports.");
        }
    }

    public static String errorMessage(Throwable error) {
        if (error == null) return "An unexpected error occurred.";
        while (error.getCause() != null && !(error instanceof SQLException) && !(error instanceof IllegalArgumentException)) {
            error = error.getCause();
        }
        if (error instanceof SQLException) {
            String state = ((SQLException) error).getSQLState();
            if ("3D000".equals(state)) return "Database not found. Check the database name (DB_NAME) and create/load it first.";
            if ((state != null && state.startsWith("28")) || "42501".equals(state)) {
                return "Login or permission denied. Check the database user, password, and access permissions.";
            }
            if ("23505".equals(state)) return "A record with that key or name already exists.";
            if ("23503".equals(state)) return "A related record is missing, or other records still reference this entry.";
            if ("23502".equals(state)) return "A required field is missing.";
            if ("23514".equals(state) || "22003".equals(state)) return "A value is outside the allowed range.";
            if ("55000".equals(state)) return "This grading scheme is finalized. Reopen it before editing assignments.";
            if ("42P01".equals(state)) return "Application tables are missing. Run sql/phase2_features.sql first.";
            if (state != null && state.startsWith("08")) return "Cannot connect to the database, or the connection was lost. Check the server, database, port, and login.";
            if (error.getCause() instanceof ClassNotFoundException) return "PostgreSQL JDBC driver is missing from the classpath.";
            return state == null ? "Database operation failed." : "Database operation failed (SQLSTATE " + state + ").";
        }
        return error.getMessage() == null ? "An unexpected error occurred." : error.getMessage();
    }

    @Override public synchronized void close() {
        currentSession = null;
        try { connection.close(); }
        catch (SQLException error) { System.err.println(errorMessage(error)); }
    }
}
