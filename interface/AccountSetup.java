import java.io.Console;
import java.util.Arrays;

/** Run from a terminal to create the first staff login or a student's login. */
public class AccountSetup {
    private static String line(Console console, String prompt) {
        String value = console.readLine("%s", prompt);
        if (value == null) throw new IllegalArgumentException("Input ended.");
        return value.trim();
    }

    private static char[] password(Console console, boolean confirm) {
        char[] password = console.readPassword("Password: ");
        if (password == null) throw new IllegalArgumentException("Input ended.");
        if (!confirm) return password;
        char[] repeated = null;
        try {
            repeated = console.readPassword("Confirm password: ");
            if (repeated == null || !Arrays.equals(password, repeated)) {
                throw new IllegalArgumentException("Passwords do not match.");
            }
            return password;
        } catch (RuntimeException error) {
            Arrays.fill(password, '\0');
            throw error;
        } finally {
            if (repeated != null) Arrays.fill(repeated, '\0');
        }
    }

    public static void main(String[] args) {
        if (args.length != 3) {
            System.err.println("Usage: AccountSetup <database> <port> <database-user>");
            System.exit(1);
        }
        Console console = System.console();
        if (console == null) {
            System.err.println("Run account setup in a terminal so passwords can be entered without echo.");
            System.exit(1);
        }
        char[] secret = null;
        int status = 0;
        try (GradeDatabase database = new GradeDatabase(args[0], args[1], args[2])) {
            if (!database.hasAccounts()) {
                console.printf("Create the first staff login. This requires the database owner's connection.\n");
                String username = line(console, "New staff username: ");
                secret = password(console, true);
                database.bootstrapStaff(username, secret);
                console.printf("Staff login created. Open the app and log in.\n");
            } else {
                console.printf("Log in as staff to create a student login.\n");
                String username = line(console, "Staff username: ");
                secret = password(console, false);
                GradeDatabase.Session session = database.login(username, secret);
                Arrays.fill(secret, '\0');
                secret = null;
                if (!session.staff) throw new IllegalArgumentException("Staff login required.");
                String studentUsername = line(console, "New student username: ");
                int sid;
                try { sid = Integer.parseInt(line(console, "Student ID: ")); }
                catch (NumberFormatException error) {
                    throw new IllegalArgumentException("Student ID must be a positive whole number.");
                }
                secret = password(console, true);
                database.createStudentAccount(studentUsername, secret, sid);
                console.printf("Student login created.\n");
            }
        } catch (Exception error) {
            System.err.println(GradeDatabase.errorMessage(error));
            status = 1;
        } finally {
            if (secret != null) Arrays.fill(secret, '\0');
        }
        if (status != 0) System.exit(status);
    }
}
