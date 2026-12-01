import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/* Adapted from the instructor-provided IMDbExplorer.java Swing/JDBC starter. */
public class GradeExplorer {
    private final String databaseName, port, user;
    private GradeDatabase db;
    private GradeDatabase.Session session;
    private JFrame frame;
    private JPanel content;
    private CardLayout screens;
    private JTabbedPane tabs;
    private JPanel recordsPanel, reportsPanel, coursesPanel;
    private final JTextField loginUsername = named(new JTextField(20), "loginUsername");
    private final JPasswordField loginPassword = named(new JPasswordField(20), "loginPassword");
    private final JButton login = named(new JButton("Sign in"), "login");
    private final JButton logout = named(new JButton("Sign out"), "logout");
    private final JLabel identity = new JLabel("Sign in");
    private final JLabel loginHint = new JLabel("Use your staff or student account.");
    private final JTable studentCourses = table("studentCoursesTable");
    private final JLabel status = named(new JLabel("Connecting..."), "status");
    private final JButton connect = named(new JButton("Reconnect"), "connect");
    private final JComboBox<GradeDatabase.Entity> entity = named(
        new JComboBox<>(GradeDatabase.Entity.values()), "entity");
    private final JComboBox<GradeDatabase.Report> report = named(
        new JComboBox<>(GradeDatabase.Report.values()), "report");
    private final JTable records = table("recordsTable");
    private final JTable reportResults = table("reportTable");
    private final JTextField search = named(new JTextField(), "recordSearch");
    private final JPanel recordFields = new JPanel(new GridBagLayout());
    private final JPanel reportFields = new JPanel(new GridBagLayout());
    private final Map<String, JTextField> recordInputs = new LinkedHashMap<>();
    private final Map<String, JTextField> reportInputs = new LinkedHashMap<>();
    private final JButton add = named(new JButton("Add record"), "addRecord");
    private final JButton update = named(new JButton("Save changes"), "updateRecord");
    private final JButton delete = named(new JButton("Delete record"), "deleteRecord");
    private final JButton finalizeScheme = named(new JButton("Finalize weights"), "finalizeScheme");
    private final JButton reopenScheme = named(new JButton("Reopen weights"), "reopenScheme");
    private final JButton studentLogin = named(new JButton("Create student login"), "createStudentLogin");
    private final JLabel schemeStatus = named(new JLabel(" "), "schemeStatus");
    private final JLabel recordHint = new JLabel(" ");
    private boolean busy, selectedRecord, changingRows, schemeFinalized;

    public GradeExplorer(String databaseName, String port, String user) {
        this.databaseName = databaseName;
        this.port = port;
        this.user = user;
    }

    public static void main(String[] args) {
        if (args.length != 3) {
            System.err.println("Usage: java GradeExplorer <dbname> <port> <user>");
            System.exit(1);
        }
        SwingUtilities.invokeLater(() -> new GradeExplorer(args[0], args[1], args[2]).start());
    }

    public void start() {
        frame = new JFrame("CS166 Grade Database");
        frame.setName("gradeExplorer");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (busy) {
                    JOptionPane.showMessageDialog(frame, "Wait for the current operation to finish.");
                    return;
                }
                frame.dispose();
                if (db != null) db.close();
            }
        });
        frame.setSize(1100, 720);
        frame.setMinimumSize(new Dimension(900, 620));
        frame.setLocationRelativeTo(null);
        frame.setLayout(new BorderLayout(8, 8));
        JLabel title = new JLabel("Grade Database");
        title.setFont(new Font("SansSerif", Font.BOLD, 24));
        title.setBorder(BorderFactory.createEmptyBorder(12, 14, 4, 14));
        JPanel header = new JPanel(new BorderLayout(10, 0));
        header.add(title, BorderLayout.WEST);
        JPanel account = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 12));
        account.add(identity); account.add(logout);
        header.add(account, BorderLayout.EAST);
        frame.add(header, BorderLayout.NORTH);
        screens = new CardLayout();
        content = new JPanel(screens);
        tabs = named(new JTabbedPane(), "tabs");
        recordsPanel = recordsTab();
        reportsPanel = reportsTab();
        coursesPanel = coursesTab();
        content.add(loginPanel(), "login");
        content.add(tabs, "workspace");
        screens.show(content, "login");
        frame.add(content, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setBorder(BorderFactory.createEmptyBorder(4, 14, 10, 14));
        footer.add(status, BorderLayout.CENTER);
        footer.add(connect, BorderLayout.EAST);
        frame.add(footer, BorderLayout.SOUTH);
        connect.addActionListener(event -> connect());
        logout.addActionListener(event -> signOut());
        frame.setVisible(true);
        connect();
    }

    private JPanel loginPanel() {
        JPanel panel = basePanel();
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 8, 6, 8); c.anchor = GridBagConstraints.LINE_START;
        c.gridx = 0; c.gridy = 0; form.add(new JLabel("Username"), c);
        c.gridx = 1; form.add(loginUsername, c);
        c.gridx = 0; c.gridy = 1; form.add(new JLabel("Password"), c);
        c.gridx = 1; form.add(loginPassword, c);
        c.gridy = 2; form.add(login, c);
        c.gridx = 0; c.gridy = 3; c.gridwidth = 2; form.add(loginHint, c);
        panel.add(form, BorderLayout.NORTH);
        login.addActionListener(event -> signIn());
        loginPassword.addActionListener(event -> signIn());
        return panel;
    }

    private void signIn() {
        if (busy || db == null) return;
        String username = loginUsername.getText().trim();
        char[] password = loginPassword.getPassword();
        loginPassword.setText("");
        runTask("Signing in...", () -> {
            try { return db.login(username, password); }
            finally { Arrays.fill(password, '\0'); }
        }, authenticated -> {
            session = authenticated;
            tabs.removeAll();
            GradeDatabase.Report[] available;
            if (session.staff) {
                tabs.addTab("Records", recordsPanel);
                available = GradeDatabase.Report.values();
            } else {
                tabs.addTab("My courses", coursesPanel);
                available = new GradeDatabase.Report[] {GradeDatabase.Report.CURRENT_GRADE,
                    GradeDatabase.Report.REMAINING_UNITS, GradeDatabase.Report.UNSUBMITTED,
                    GradeDatabase.Report.AVERAGE};
            }
            report.setModel(new DefaultComboBoxModel<>(available));
            configureReportFields();
            tabs.addTab("Reports", reportsPanel);
            identity.setText(session.staff ? "Staff: " + session.username
                : "Student " + session.sid + ": " + session.username);
            screens.show(content, "workspace");
            setBusy(false);
            if (session.staff) loadRecords(); else loadStudentCourses();
        });
    }

    private void signOut() {
        if (busy || db == null) return;
        db.logout(); session = null;
        changingRows = true;
        try { records.setModel(new DefaultTableModel()); records.clearSelection(); }
        finally { changingRows = false; }
        reportResults.setModel(new DefaultTableModel());
        studentCourses.setModel(new DefaultTableModel());
        for (JTextField input : reportInputs.values()) input.setText("");
        clearRecord();
        tabs.removeAll();
        loginPassword.setText(""); loginUsername.setText("");
        identity.setText("Sign in"); loginHint.setText("Use your staff or student account.");
        screens.show(content, "login");
        setBusy(false); status.setText("Signed out.");
    }

    private JPanel coursesTab() {
        JPanel panel = basePanel();
        JButton refresh = named(new JButton("Refresh my courses"), "refreshStudentCourses");
        refresh.addActionListener(event -> loadStudentCourses());
        panel.add(refresh, BorderLayout.NORTH);
        panel.add(new JScrollPane(studentCourses), BorderLayout.CENTER);
        panel.add(new JLabel("Only your enrollments and grades are shown."), BorderLayout.SOUTH);
        return panel;
    }

    private void loadStudentCourses() {
        if (busy || db == null || session == null || session.staff) return;
        runTask("Loading your courses...", () -> db.studentCourses(), rows -> {
            setRows(studentCourses, rows);
            status.setText("Your courses: " + rows.rows.size() + " row(s)");
        });
    }

    private JPanel recordsTab() {
        JPanel panel = basePanel();
        entity.setSelectedItem(GradeDatabase.Entity.STUDENT);
        JPanel top = new JPanel(new BorderLayout(12, 0));
        top.add(entity, BorderLayout.WEST);
        JButton find = named(new JButton("Search"), "searchRecords");
        JPanel searchBar = new JPanel(new BorderLayout(6, 0));
        searchBar.add(new JLabel("Search:"), BorderLayout.WEST);
        searchBar.add(search, BorderLayout.CENTER);
        searchBar.add(find, BorderLayout.EAST);
        search.setToolTipText("Search names, IDs, terms, or other displayed values. Blank shows all records.");
        top.add(searchBar, BorderLayout.CENTER);
        panel.add(top, BorderLayout.NORTH);

        JPanel editor = new JPanel(new BorderLayout(8, 10));
        editor.setBorder(BorderFactory.createTitledBorder("Record details"));
        JPanel editorTop = new JPanel(new BorderLayout(4, 8));
        editorTop.add(recordHint, BorderLayout.NORTH);
        editorTop.add(recordFields, BorderLayout.CENTER);
        editor.add(editorTop, BorderLayout.NORTH);
        JPanel actions = new JPanel(new GridLayout(0, 1, 5, 5));
        JButton fresh = named(new JButton("New / clear"), "newRecord");
        actions.add(fresh); actions.add(add); actions.add(update); actions.add(delete);
        actions.add(studentLogin); actions.add(finalizeScheme); actions.add(reopenScheme);
        actions.add(schemeStatus);
        editor.add(actions, BorderLayout.SOUTH);
        editor.setPreferredSize(new Dimension(330, 400));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
            new JScrollPane(records), new JScrollPane(editor));
        split.setResizeWeight(0.68);
        split.setDividerLocation(700);
        panel.add(split, BorderLayout.CENTER);
        panel.add(new JLabel("Select a row to edit it. Key fields stay fixed. Blank optional grades/dates mean unknown."), BorderLayout.SOUTH);

        entity.addActionListener(event -> {
            makeFields(recordFields, recordInputs, selectedEntity().fields, "record.");
            changingRows = true;
            try { records.setModel(new DefaultTableModel()); }
            finally { changingRows = false; }
            search.setText("");
            clearRecord();
            if (db != null) loadRecords();
        });
        records.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !changingRows) showSelectedRecord();
        });
        find.addActionListener(event -> loadRecords());
        search.addActionListener(event -> loadRecords());
        fresh.addActionListener(event -> clearRecord());
        add.addActionListener(event -> saveRecord(false));
        update.addActionListener(event -> saveRecord(true));
        delete.addActionListener(event -> deleteRecord());
        studentLogin.addActionListener(event -> createStudentLogin());
        finalizeScheme.addActionListener(event -> changeScheme(true));
        reopenScheme.addActionListener(event -> changeScheme(false));
        makeFields(recordFields, recordInputs, selectedEntity().fields, "record.");
        clearRecord();
        return panel;
    }

    private JPanel reportsTab() {
        JPanel panel = basePanel();
        JPanel controls = new JPanel(new BorderLayout(10, 8));
        controls.add(report, BorderLayout.NORTH);
        controls.add(reportFields, BorderLayout.CENTER);
        JButton run = named(new JButton("Run report"), "runReport");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.add(run);
        controls.add(buttons, BorderLayout.SOUTH);
        panel.add(controls, BorderLayout.NORTH);
        panel.add(new JScrollPane(reportResults), BorderLayout.CENTER);
        panel.add(new JLabel("Percentages use 0-100. Current grade excludes ungraded work; unknown values are shown explicitly."), BorderLayout.SOUTH);
        report.addActionListener(event -> {
            configureReportFields();
            reportResults.setModel(new DefaultTableModel());
        });
        run.addActionListener(event -> {
            try {
                GradeDatabase.Report chosen = selectedReport();
                Object[] values = values(chosen.fields, reportInputs);
                runTask("Running report...", () -> db.report(chosen, values), rows -> {
                    setRows(reportResults, rows);
                    status.setText(chosen + ": " + rows.rows.size() + " row(s)");
                });
            } catch (IllegalArgumentException error) { showError(error); }
        });
        configureReportFields();
        return panel;
    }

    private void configureReportFields() {
        makeFields(reportFields, reportInputs, selectedReport().fields, "report.");
        if (session != null && !session.staff && reportInputs.containsKey("sid")) {
            reportInputs.get("sid").setText(session.sid.toString());
            reportInputs.get("sid").setEditable(false);
        }
    }

    private GradeDatabase.Entity selectedEntity() {
        return (GradeDatabase.Entity) entity.getSelectedItem();
    }

    private GradeDatabase.Report selectedReport() {
        return (GradeDatabase.Report) report.getSelectedItem();
    }

    private void connect() {
        if (busy) return;
        runTask("Connecting to " + databaseName + "...", () -> {
                GradeDatabase connected = new GradeDatabase(databaseName, port, user);
                try { return new Connected(connected, connected.hasAccounts()); }
                catch (Exception error) { connected.close(); throw error; }
            }, connected -> {
                db = connected.database;
                loginHint.setText(connected.hasAccounts ? "Use your staff or student account."
                    : "No accounts yet. Run ./interface/compile.sh --setup in Terminal.");
                status.setText("Connected. Sign in to continue.");
                setBusy(false);
            });
    }

    private void loadRecords() {
        if (db == null || busy || session == null || !session.staff) return;
        GradeDatabase.Entity chosen = selectedEntity();
        String term = search.getText().trim();
        runTask("Searching...", () -> db.list(chosen, term), rows -> {
            changingRows = true;
            try { setRows(records, rows); }
            finally { changingRows = false; }
            clearRecord();
            status.setText(chosen + ": " + rows.rows.size() + " row(s), database " + databaseName);
        });
    }

    private void clearRecord() {
        selectedRecord = false;
        schemeFinalized = false;
        schemeStatus.setText(" ");
        changingRows = true;
        try { records.clearSelection(); }
        finally { changingRows = false; }
        for (JTextField input : recordInputs.values()) {
            input.setText(""); input.setEditable(true);
        }
        recordHint.setText("New record (* required)");
        updateButtons();
    }

    private Object[] sectionValues() {
        GradeDatabase.Field[] fields = Arrays.copyOf(GradeDatabase.Entity.TEACH.fields, 4);
        return values(fields, recordInputs);
    }

    private void changeScheme(boolean finalize) {
        if (busy || !selectedRecord) return;
        try {
            Object[] key = sectionValues();
            runTask(finalize ? "Finalizing weights..." : "Reopening weights...",
                () -> finalize ? db.finalizeScheme(key) : db.reopenScheme(key), message -> {
                    schemeFinalized = finalize;
                    schemeStatus.setText(finalize ? "Finalized" : "Draft");
                    status.setText(message); updateButtons();
                });
        } catch (IllegalArgumentException error) { showError(error); }
    }

    private void createStudentLogin() {
        if (busy || !selectedRecord) return;
        JTextField username = new JTextField(18);
        JPasswordField password = new JPasswordField(18);
        JPasswordField confirm = new JPasswordField(18);
        JPanel form = new JPanel(new GridLayout(0, 2, 6, 6));
        form.add(new JLabel("Username")); form.add(username);
        form.add(new JLabel("Password")); form.add(password);
        form.add(new JLabel("Confirm password")); form.add(confirm);
        if (JOptionPane.showConfirmDialog(frame, form, "Create student login",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            password.setText(""); confirm.setText(""); return;
        }
        char[] first = password.getPassword(), second = confirm.getPassword();
        password.setText(""); confirm.setText("");
        if (!Arrays.equals(first, second)) {
            Arrays.fill(first, '\0'); Arrays.fill(second, '\0');
            showError(new IllegalArgumentException("The passwords do not match.")); return;
        }
        Arrays.fill(second, '\0');
        int sid = Integer.parseInt(recordInputs.get("sid").getText());
        String name = username.getText();
        runTask("Creating student login...", () -> {
            try { db.createStudentAccount(name, first, sid); return "Student login created."; }
            finally { Arrays.fill(first, '\0'); }
        }, status::setText);
    }

    private void showSelectedRecord() {
        int row = records.getSelectedRow();
        if (row < 0) return;
        int modelRow = records.convertRowIndexToModel(row);
        GradeDatabase.Field[] fields = selectedEntity().fields;
        for (int i = 0; i < fields.length; i++) {
            Object value = records.getModel().getValueAt(modelRow, i);
            JTextField input = recordInputs.get(fields[i].name);
            input.setText(value == null ? "" : value.toString());
            input.setEditable(!fields[i].key);
        }
        selectedRecord = true;
        boolean mutable = false;
        for (GradeDatabase.Field field : fields) if (!field.key) mutable = true;
        recordHint.setText(mutable ? "Editing selected record" : "Delete and add again to change this record.");
        updateButtons();
        if (selectedEntity() == GradeDatabase.Entity.TEACH && session != null && session.staff) {
            Object[] key = sectionValues();
            runTask("Checking section weights...", () -> db.schemeStatus(key), message -> {
                schemeFinalized = message.startsWith("Finalized");
                schemeStatus.setText(message);
                status.setText(message);
                updateButtons();
            });
        }
    }

    private void saveRecord(boolean editing) {
        if (busy || db == null) return;
        try {
            GradeDatabase.Entity chosen = selectedEntity();
            Object[] values = values(chosen.fields, recordInputs);
            String term = search.getText().trim();
            runTask("Saving record...", () -> {
                String message = editing ? db.update(chosen, values) : db.insert(chosen, values);
                return new Saved(message, db.list(chosen, term));
            }, saved -> {
                changingRows = true;
                try { setRows(records, saved.rows); }
                finally { changingRows = false; }
                clearRecord();
                status.setText(saved.message + " " + saved.rows.rows.size() + " row(s)");
            });
        } catch (IllegalArgumentException error) { showError(error); }
    }

    private void deleteRecord() {
        if (busy || db == null || !selectedRecord) return;
        if (JOptionPane.showConfirmDialog(frame, "Delete this selected record?", "Delete record",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return;
        try {
            GradeDatabase.Entity chosen = selectedEntity();
            Object[] values = values(chosen.fields, recordInputs);
            String term = search.getText().trim();
            runTask("Deleting record...", () -> new Saved(db.delete(chosen, values), db.list(chosen, term)), saved -> {
                changingRows = true;
                try { setRows(records, saved.rows); }
                finally { changingRows = false; }
                clearRecord();
                status.setText(saved.message + " " + saved.rows.rows.size() + " row(s)");
            });
        } catch (IllegalArgumentException error) { showError(error); }
    }

    private static Object[] values(GradeDatabase.Field[] fields, Map<String, JTextField> inputs) {
        String[] values = new String[fields.length];
        for (int i = 0; i < fields.length; i++) values[i] = inputs.get(fields[i].name).getText();
        return GradeDatabase.parse(fields, values);
    }

    private static void makeFields(JPanel panel, Map<String, JTextField> inputs,
                                   GradeDatabase.Field[] fields, String prefix) {
        panel.removeAll(); inputs.clear();
        for (int i = 0; i < fields.length; i++) {
            GradeDatabase.Field field = fields[i];
            GridBagConstraints c = new GridBagConstraints();
            c.gridy = i; c.gridx = 0; c.anchor = GridBagConstraints.LINE_START;
            c.insets = new Insets(4, 5, 4, 8);
            panel.add(new JLabel(field.label + (field.optional ? "" : " *")), c);
            JTextField input = named(new JTextField(15), prefix + field.name);
            if (field.kind == GradeDatabase.Kind.TERM) input.setToolTipText("YYYY-Quarter, for example 2026-Fall");
            if (field.kind == GradeDatabase.Kind.DATE) input.setToolTipText("YYYY-MM-DD; blank means unknown");
            if (field.kind == GradeDatabase.Kind.GRADE) input.setToolTipText("0-100; blank means ungraded");
            c.gridx = 1; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
            panel.add(input, c); inputs.put(field.name, input);
        }
        panel.revalidate(); panel.repaint();
    }

    private <T> void runTask(String message, Callable<T> task, Consumer<T> success) {
        if (busy) return;
        setBusy(true); status.setText(message);
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return task.call(); }
            @Override protected void done() {
                setBusy(false);
                try { success.accept(get()); }
                catch (InterruptedException error) { Thread.currentThread().interrupt(); showError(error); }
                catch (ExecutionException error) { showError(error.getCause()); }
                catch (RuntimeException error) { showError(error); }
            }
        }.execute();
    }

    private void setBusy(boolean value) {
        busy = value;
        frame.getRootPane().putClientProperty("busy", value);
        enable(content, !busy && db != null);
        connect.setEnabled(!busy && db == null);
        connect.setVisible(db == null);
        updateButtons();
    }

    private void updateButtons() {
        boolean ready = db != null && !busy && session != null && session.staff;
        boolean mutable = false;
        for (GradeDatabase.Field field : selectedEntity().fields) if (!field.key) mutable = true;
        add.setEnabled(ready && !selectedRecord);
        update.setEnabled(ready && selectedRecord && mutable);
        delete.setEnabled(ready && selectedRecord);
        boolean section = selectedEntity() == GradeDatabase.Entity.TEACH;
        finalizeScheme.setVisible(section); reopenScheme.setVisible(section); schemeStatus.setVisible(section);
        finalizeScheme.setEnabled(ready && selectedRecord && !schemeFinalized);
        reopenScheme.setEnabled(ready && selectedRecord && schemeFinalized);
        studentLogin.setVisible(selectedEntity() == GradeDatabase.Entity.STUDENT);
        studentLogin.setEnabled(ready && selectedRecord && selectedEntity() == GradeDatabase.Entity.STUDENT);
        logout.setVisible(session != null); logout.setEnabled(!busy && session != null);
        login.setEnabled(!busy && db != null && session == null);
    }

    private void showError(Throwable error) {
        String message = GradeDatabase.errorMessage(error);
        status.setText("Error: " + message);
        JOptionPane.showMessageDialog(frame, message, "Error", JOptionPane.ERROR_MESSAGE);
    }

    private static void enable(Container parent, boolean enabled) {
        for (Component component : parent.getComponents()) {
            component.setEnabled(enabled);
            if (component instanceof Container) enable((Container) component, enabled);
        }
    }

    private static JPanel basePanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        return panel;
    }

    private static JTable table(String name) {
        JTable table = named(new JTable(), name);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        table.setRowHeight(24);
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                    boolean focus, int row, int column) {
                return super.getTableCellRendererComponent(t, value == null ? "(unknown)" : value,
                    selected, focus, row, column);
            }
        };
        table.setDefaultRenderer(Object.class, renderer);
        table.setDefaultRenderer(Number.class, renderer);
        table.setDefaultRenderer(java.util.Date.class, renderer);
        return table;
    }

    private static void setRows(JTable table, GradeDatabase.Rows rows) {
        table.setModel(new DefaultTableModel(rows.rows.toArray(new Object[0][]), rows.columns) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
            @Override public Class<?> getColumnClass(int column) {
                for (int row = 0; row < getRowCount(); row++) {
                    Object value = getValueAt(row, column);
                    if (value != null) return value.getClass();
                }
                return Object.class;
            }
        });
        for (int i = 0; i < rows.columns.length; i++) {
            String label = columnLabel(rows.columns[i]);
            table.getColumnModel().getColumn(i).setHeaderValue(label);
            table.getColumnModel().getColumn(i).setMinWidth(Math.max(65, label.length() * 7 + 16));
        }
    }

    private static String columnLabel(String column) {
        switch (column) {
            case "sid": return "Student ID";
            case "pid": return "Professor ID";
            case "cid": return "Course ID";
            case "did": case "dept": return "Department ID";
            case "name": return "Name";
            case "coursenumber": return "Course number";
            case "sectionnumber": return "Section";
            case "manageby": return "Manager ID";
            case "unit": return "Units";
            case "unitrequirement": return "Units required";
            case "id": return "Assignment ID";
            case "weight": return "Weight (%)";
            case "grade": return "Grade (%)";
            case "duedate": return "Due date";
            case "turnindate": return "Submitted";
            case "avg_grade": return "Average (%)";
            case "current_grade": return "Current (%)";
            case "graded_weight": return "Graded weight (%)";
            case "total_weight": return "Total weight (%)";
            case "remaining_units": return "Units remaining";
            default: return Character.toUpperCase(column.charAt(0)) + column.substring(1).replace('_', ' ');
        }
    }

    private static <T extends JComponent> T named(T component, String name) {
        component.setName(name);
        return component;
    }

    private static class Saved {
        final String message;
        final GradeDatabase.Rows rows;
        Saved(String message, GradeDatabase.Rows rows) { this.message = message; this.rows = rows; }
    }

    private static class Connected {
        final GradeDatabase database;
        final boolean hasAccounts;
        Connected(GradeDatabase database, boolean hasAccounts) {
            this.database = database; this.hasAccounts = hasAccounts;
        }
    }
}
