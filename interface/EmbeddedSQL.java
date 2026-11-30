/*
 * Template JAVA User Interface
 * =============================
 *
 * Database Management Systems
 * Department of Computer Science &amp; Engineering
 * University of California - Riverside
 *
 * Target DBMS: 'Postgres'
 *
 */


import java.sql.DriverManager;
import java.sql.Connection;
import java.sql.Statement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.io.File;
import java.io.FileReader;
import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * This class defines a simple embedded SQL utility class that is designed to
 * work with PostgreSQL JDBC drivers.
 *
 */
public class EmbeddedSQL {

   // reference to physical database connection.
   private Connection _connection = null;

   // handling the keyboard inputs through a BufferedReader
   // This variable can be global for convenience.
   static BufferedReader in = new BufferedReader(
                                new InputStreamReader(System.in));

   /**
    * Creates a new instance of EmbeddedSQL
    *
    * @param hostname the MySQL or PostgreSQL server hostname
    * @param database the name of the database
    * @param username the user name used to login to the database
    * @param password the user login password
    * @throws java.sql.SQLException when failed to make a connection.
    */
   public EmbeddedSQL (String dbname, String dbport, String user, String passwd) throws SQLException {

      System.out.print("Connecting to database...");
      try{
         // constructs the connection URL
         String host = System.getenv("PGHOST");
         if (host == null || host.trim().isEmpty()) {
            host = "localhost";
         }
         String url = "jdbc:postgresql://" + host + ":" + dbport + "/" + dbname;
         System.out.println ("Connection URL: " + url + "\n");

         // obtain a physical connection
         String password = System.getenv("PGPASSWORD");
         if (password == null) {
            password = passwd;
         }
         this._connection = DriverManager.getConnection(url, user, password);
         System.out.println("Done");
      }catch (Exception e){
         System.err.println("Error - Unable to Connect to Database: " + e.getMessage() );
         System.out.println("Make sure you started postgres on this machine");
         System.exit(-1);
      }//end catch
   }//end EmbeddedSQL

   /**
    * Method to execute an update SQL statement.  Update SQL instructions
    * includes CREATE, INSERT, UPDATE, DELETE, and DROP.
    *
    * @param sql the input SQL string
    * @throws java.sql.SQLException when update failed
    */
   public void executeUpdate (String sql) throws SQLException {
      // creates a statement object
      Statement stmt = this._connection.createStatement ();

      // issues the update instruction
      stmt.executeUpdate (sql);

      // close the instruction
      stmt.close ();
   }//end executeUpdate

   /**
    * Method to execute an input query SQL instruction (i.e. SELECT).  This
    * method issues the query to the DBMS and outputs the results to
    * standard out.
    *
    * @param query the input query string
    * @return the number of rows returned
    * @throws java.sql.SQLException when failed to execute the query
    */
   public int executeQuery (String query) throws SQLException {
      // creates a statement object
      Statement stmt = this._connection.createStatement ();

      // issues the query instruction
      ResultSet rs = stmt.executeQuery (query);

      /*
       ** obtains the metadata object for the returned result set.  The metadata
       ** contains row and column info.
       */
      ResultSetMetaData rsmd = rs.getMetaData ();
      int numCol = rsmd.getColumnCount ();
      int rowCount = 0;

      // iterates through the result set and output them to standard out.
      boolean outputHeader = true;
      while (rs.next()){
	 if(outputHeader){
	    for(int i = 1; i <= numCol; i++){
		System.out.print(rsmd.getColumnName(i) + "\t");
	    }
	    System.out.println();
	    outputHeader = false;
	 }
         for (int i=1; i<=numCol; ++i)
            System.out.print (rs.getString (i) + "\t");
         System.out.println ();
         ++rowCount;
      }//end while
      stmt.close ();
      return rowCount;
   }//end executeQuery

   /**
    * Method to close the physical connection if it is open.
    */
   public void cleanup(){
      try{
         if (this._connection != null){
            this._connection.close ();
         }//end if
      }catch (SQLException e){
         // ignored.
      }//end try
   }//end cleanup

   /**
    * The main execution method
    *
    * @param args the command line arguments this inclues the <mysql|pgsql> <login file>
    */
   public static void main (String[] args) {
      if (args.length != 3) {
         System.err.println (
            "Usage: " +
            "java [-classpath <classpath>] " +
            EmbeddedSQL.class.getName () +
            " <dbname> <port> <user>");
         return;
      }//end if
      
      Greeting();
      EmbeddedSQL esql = null;
      try{
         // use postgres JDBC driver.
         Class.forName ("org.postgresql.Driver").newInstance ();
         // instantiate the EmbeddedSQL object and creates a physical
         // connection.
         String dbname = args[0];
         String dbport = args[1];
         String user = args[2];
         esql = new EmbeddedSQL (dbname, dbport, user, "");

         boolean keepon = true;
         while(keepon) {
            // These are sample SQL statements
            System.out.println("MAIN MENU");
            System.out.println("---------");
            System.out.println("0. Insert new record");
            System.out.println("1. Find average grade of assignments with assignment id");
            System.out.println("2. Find current grade of a student for a course");
            System.out.println("3. Find the remaining unit requirements for a student");
            System.out.println("4. Find students that took all courses in their department"); 
            System.out.println("5. List the students grade from highest to lowest of an assignment");
            System.out.println("6. Find assignments student have not turned in");
            System.out.println("7. Update an exisiting record");
            System.out.println("8. Delete an exisiting record");
            System.out.println("9. Search for records");
            System.out.println("10. < EXIT");

            switch (readChoice()){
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
               case 10: keepon = false; break;
               default : System.out.println("Unrecognized choice!"); break;
            }//end switch
         }//end while
      }catch(Exception e) {
         System.err.println (e.getMessage ());
      }finally{
         // make sure to cleanup the created table and close the connection.
         try{
            if(esql != null) {
               System.out.print("Disconnecting from database...");
               esql.cleanup ();
               System.out.println("Done\n\nBye !");
            }//end if
         }catch (Exception e) {
            // ignored.
         }//end try
      }//end try
   }//end main
   
   public static void Greeting(){
      System.out.println(
         "\n\n*******************************************************\n" +
         "              User Interface      	               \n" +
         "*******************************************************\n");
   }//end Greeting

   /*
    * Reads the users choice given from the keyboard
    * @int
    **/
   public static int readChoice() {
      int input;
      // returns only if a correct value is given.
      do {
         System.out.print("Please make your choice: ");
         try { // read the integer, parse it and break.
            input = Integer.parseInt(in.readLine());
            break;
         }catch (Exception e) {
            System.out.println("Your input is invalid!");
            continue;
         }//end try
      }while (true);
      return input;
   }//end readChoice

   public static void QueryExample(EmbeddedSQL esql){
      try{
         System.out.println("\t--- Insert Record ---");
         System.out.println("\t1. professor");
         System.out.println("\t2. course");
         System.out.println("\t3. department");
         System.out.println("\t4. worksin");
         System.out.println("\t5. student");
         System.out.println("\t6. teach");
         System.out.println("\t7. assignment");
         System.out.println("\t8. enroll");
         System.out.println("\t9. < EXIT");
         System.out.print("\tEnter table choice (1-9): ");
         int choice = Integer.parseInt(in.readLine().trim());

         String query = "";
         switch (choice) {
            // professor
            case 1: { 
               System.out.print("\tEnter professor pid: ");
               String pid = in.readLine();
               System.out.print("\tEnter professor name: ");
               String name = in.readLine();

               String check = "SELECT 1 FROM professor WHERE pid = " + pid;
               int result = esql.executeQuery(check);
               if (result > 0) {
                  System.out.println("\tError: A professor with pid " + pid + " already exists.");
                  query = null;
               } 
               else {
                  query = "INSERT INTO professor (pid, name) VALUES (" + pid + ", '" + name + "')";
               }
               break;
            }
            // course
            case 2: {
               System.out.print("\tEnter course cid: ");
               String cid = in.readLine();
               System.out.print("\tEnter course number: ");
               String coursenumber = in.readLine();
               System.out.print("\tEnter course units: ");
               String unit = in.readLine();

               String check = "SELECT 1 FROM course WHERE cid = " + cid;
               int result = esql.executeQuery(check);
               if (result > 0) {
                  System.out.println("\tError: A course with cid " + cid + " already exists.");
                  query = null;
               } 
               else {
                  query = "INSERT INTO course (cid, coursenumber, unit) VALUES (" + cid + ", " + coursenumber + ", " + unit + ")";
               }
               break;
            }
            // department
            case 3: {
               System.out.print("\tEnter department did: ");
               String did = in.readLine();
               System.out.print("\tEnter department name: ");
               String name = in.readLine();
               System.out.print("\tEnter department manager's pid: ");
               String manageBy = in.readLine();

               String check1 = "SELECT 1 FROM department WHERE did = " + did;
               String check2 = "SELECT 1 FROM department WHERE LOWER(name) = LOWER('" + name + "')";
               String check3 = "SELECT 1 FROM professor WHERE pid = " + manageBy;
               if (esql.executeQuery(check1) > 0) {
                  System.out.println("\tError: A department with did " + did + " already exists.");
                  query = null;
               } 
               else if (esql.executeQuery(check2) > 0) {
                  System.out.println("\tError: A department named '" + name + "' already exists.");
                  query = null;
               }
               else if (esql.executeQuery(check3) == 0) {
                  System.out.println("\tError: Manager professor with pid " + manageBy + " does not exist.");
                  query = null;
               }
               else {
                  boolean prevAutoCommit = esql._connection.getAutoCommit();
                  try {
                     esql._connection.setAutoCommit(false);

                     String dept = "INSERT INTO department (did, name, manageby) VALUES (" +
                                    did + ", '" + name + "', " + manageBy + ")";
                     esql.executeUpdate(dept);

                     String worksin = "INSERT INTO worksin (pid, did) VALUES (" + manageBy + ", " + did + ")";
                     esql.executeUpdate(worksin);

                     esql._connection.commit();
                  } catch (Exception txEx) {
                     esql._connection.rollback();
                     throw txEx;
                  } finally {
                     esql._connection.setAutoCommit(prevAutoCommit);
                  }
                  query = null;
               }
               break;
            }
            // works in
            case 4: {
               System.out.print("\tEnter professor pid: ");
               String pid = in.readLine();
               System.out.print("\tEnter department did: ");
               String did = in.readLine();

               String check1 = "SELECT 1 FROM worksin WHERE pid = " + pid + " AND did = " + did;
               String check2 = "SELECT 1 FROM professor WHERE pid = " + pid;
               String check3 = "SELECT 1 FROM department WHERE did = " + did;
               if (esql.executeQuery(check1) > 0) {
                  System.out.println("\tError: This professor already works in this department.");
                  query = null;
               } 
               else if (esql.executeQuery(check2) == 0){
                  System.out.println("\tError: A professor with pid " + pid + " does not exists.");
                  query = null;
               }
               else if (esql.executeQuery(check3) == 0){
                  System.out.println("\tError: A department with did " + did + " does not exists.");
                  query = null;
               }
               else {
                  query = "INSERT INTO worksin (pid, did) VALUES (" + pid + ", " + did + ")";
               }
               break;
            }
            // student
            case 5: {
               System.out.print("\tEnter student sid: ");
               String sid = in.readLine();
               System.out.print("\tEnter student name: ");
               String name = in.readLine();
               System.out.print("\tEnter department did: ");
               String dept = in.readLine();
               System.out.print("\tEnter units requirement: ");
               String unitRequirement = in.readLine();

               String check1 = "SELECT 1 FROM student WHERE sid = " + sid;
               String check2 = "SELECT 1 FROM department WHERE did = " + dept;
               if (esql.executeQuery(check1) > 0) {
                  System.out.println("\tError: A student with sid " + sid + " already exists.");
                  query = null;
               } 
               else if (esql.executeQuery(check2) == 0) {
                  System.out.println("\tError: A department with did " + dept + " does not exists.");
                  query = null;
               }
               else {
                  query = "INSERT INTO student (sid, name, dept, unitrequirement) VALUES (" + sid + ", '" + name + "', " + dept + ", " + unitRequirement + ")";
               }
               break;
            }
            // teach
            case 6: {
               System.out.print("\tEnter professor pid: ");
               String pid = in.readLine();
               System.out.print("\tEnter course cid: ");
               String cid = in.readLine();
               System.out.print("\tEnter course section number: ");
               String sectionnumber = in.readLine();
               System.out.print("\tEnter term (YYYY-Quarter, e.g., 2026-Fall): ");
               String term = in.readLine();
               if (term == null || !term.matches("^\\d{4}-(Fall|Winter|Spring|Summer)$")) {
                  System.out.println("\tError: Term must be in YYYY-Quarter format (e.g., 2026-Fall).");
                  query = null;
                  break;
               }
               System.out.print("\tEnter department did: ");
               String dept = in.readLine();

               String check1 = "SELECT 1 FROM teach WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "'";
               String check2 = "SELECT 1 FROM course WHERE cid = " + cid;
               String check3 = "SELECT 1 FROM department WHERE did = " + dept;
               String check4 = "SELECT 1 FROM worksin WHERE pid = " + pid + " AND did = " + dept;
               if (esql.executeQuery(check1) > 0) {
                  System.out.println("\tError: A course with cid " + cid + ", section number " + sectionnumber + " taught by the professor with pid " + pid + " already exists.");
                  query = null;
               } 
               else if (esql.executeQuery(check2) == 0){
                  System.out.println("\tError: A course with cid " + cid + " does not exists.");
                  query = null;
               }
               else if (esql.executeQuery(check3) == 0){
                  System.out.println("\tError: A department with did " + dept + " does not exists.");
                  query = null;
               }
               else if (esql.executeQuery(check4) == 0){
                  System.out.println("\tError: The professor with pid " + pid + " does not work in the department with did " + dept + ".");
                  query = null;
               }
               else {
                  query = "INSERT INTO teach (pid, cid, sectionnumber, term, dept) VALUES (" + pid + ", " + cid + ", " + sectionnumber + ", '" + term + "', " + dept + ")";
               }
               break;
            }
            // assignment
            case 7: {
               System.out.print("\tEnter professor pid: ");
               String pid = in.readLine();
               System.out.print("\tEnter course cid: ");
               String cid = in.readLine();
               System.out.print("\tEnter course section number: ");
               String sectionnumber = in.readLine();
               System.out.print("\tEnter term: ");
               String term = in.readLine();
               System.out.print("\tEnter assignment id: ");
               String id = in.readLine();
               System.out.print("\tEnter assignment weight: ");
               String weight = in.readLine();  
               System.out.print("\tEnter assignment due date (YYYY-MM-DD): ");
               String duedate = in.readLine();

               String dueSql;
               if (duedate == null || duedate.trim().isEmpty()) {
                  dueSql = "NULL";
               } else {
                  String cleanedDate = duedate.trim();
                  try {
                     java.time.LocalDate.parse(cleanedDate);
                     dueSql = "'" + cleanedDate.replace("'", "''") + "'";
                  } catch (java.time.format.DateTimeParseException ex) {
                     System.out.println("\tError: Invalid date format. Expected YYYY-MM-DD.");
                     query = null;
                     break;
                  }
               }

               String check1 = "SELECT 1 FROM assignment WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "' AND id = " + id;
               String check2 = "SELECT 1 FROM teach WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "'";
               if (esql.executeQuery(check1) > 0) {
                  System.out.println("\tError: An assignment with id " + id + " in the course with cid " + cid + ", section number " + sectionnumber + " taught by the professor with pid " + pid + " already exists.");
                  query = null;
               } 
               else if (esql.executeQuery(check2) == 0){
                  System.out.println("\tError: The course with cid " + cid + ", section number " + sectionnumber + " taught by the professor with pid " + pid + " in the term " + term + " does not exists.");
                  query = null;
               }
               else {
                  query = "INSERT INTO assignment (pid, cid, sectionnumber, term, id, weight, duedate) VALUES (" + pid + ", " + cid + ", " + sectionnumber + ", '" + term + "', " + id + ", " + weight + ", " + dueSql + ")";
                  esql.executeUpdate(query);

                  
                  String enroll = "SELECT sid FROM enroll WHERE pid = " + pid +
                                    " AND cid = " + cid +
                                    " AND sectionnumber = " + sectionnumber +
                                    " AND term = '" + term + "'";

                  java.util.List<String> studentIds = new java.util.ArrayList<>();
                  try (java.sql.Statement stmt = esql._connection.createStatement();
                     java.sql.ResultSet rs = stmt.executeQuery(enroll)) {
                     while (rs.next()) {
                        studentIds.add(rs.getString("sid"));
                     }
                  }

                  int assignedCount = 0;
                  for (String sid : studentIds) {
                     String assign = "INSERT INTO assign (pid, cid, sectionnumber, term, id, sid, grade, turnindate) VALUES (" +
                                       pid + ", " + cid + ", " + sectionnumber + ", '" + term + "', " + id + ", " + sid + ", NULL, NULL)";
                     esql.executeUpdate(assign);
                     assignedCount++;
                  }
                  System.out.println("\tAssigned to " + assignedCount + " enrolled student(s).");
                  query = null;
               }
               break;
            }
            // enroll
            case 8: {
               System.out.print("\tEnter professor pid: ");
               String pid = in.readLine();
               System.out.print("\tEnter course cid: ");
               String cid = in.readLine();
               System.out.print("\tEnter course section number: ");
               String sectionnumber = in.readLine();
               System.out.print("\tEnter term: ");
               String term = in.readLine();
               System.out.print("\tEnter student sid: ");
               String sid = in.readLine();
           
               String check1 = "SELECT 1 FROM enroll WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "' AND sid = " + sid;
               String check2 = "SELECT 1 FROM teach WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "'";
               String check3 = "SELECT 1 FROM student WHERE sid = " + sid;
               if (esql.executeQuery(check1) > 0) {
                  System.out.println("\tError: A student with sid " + sid + " is already enrolled in the course with cid " + cid + ", section number " + sectionnumber + " taught by the professor with pid " + pid + ".");
                  query = null;
               } 
               else if (esql.executeQuery(check2) == 0){
                  System.out.println("\tError: The course with cid " + cid + ", section number " + sectionnumber + " taught by the professor with pid " + pid + " in the term " + term + " does not exists.");
                  query = null;
               }
               else if (esql.executeQuery(check3) == 0) {
                  System.out.println("\tError: A student with sid " + sid + " does not exists.");
                  query = null;
               }
               else {
                  query = "INSERT INTO enroll (pid, cid, sectionnumber, term, sid) VALUES (" + pid + ", " + cid + ", " + sectionnumber + ", '" + term + "', " + sid + ")";
                  esql.executeUpdate(query);

                  String assignment = "SELECT id FROM assignment WHERE pid = " + pid +
                                       " AND cid = " + cid +
                                       " AND sectionnumber = " + sectionnumber +
                                       " AND term = '" + term + "'";

                  java.util.List<String> assignmentIds = new java.util.ArrayList<>();
                  try (java.sql.Statement stmt = esql._connection.createStatement();
                     java.sql.ResultSet rs = stmt.executeQuery(assignment)) {
                     while (rs.next()) {
                        assignmentIds.add(rs.getString("id"));
                     }
                  }

                  int assignedCount = 0;
                  for (String assignmentId : assignmentIds) {
                     String assign = "INSERT INTO assign (pid, cid, sectionnumber, term, id, sid, grade, turnindate) VALUES (" +
                                       pid + ", " + cid + ", " + sectionnumber + ", '" + term + "', " +
                                       assignmentId + ", " + sid + ", NULL, NULL)";
                     esql.executeUpdate(assign);
                     assignedCount++;
                  }
                  System.out.println("\tAssigned " + assignedCount + " assignment(s) to student " + sid + ".");
                  query = null;
               }
               break;
            }
            case 9: {
               query = null;
               break;
            }
         }
         if (query != null) {
            esql.executeUpdate(query);
            System.out.println ("\tRecord inserted");
         }
      }catch(Exception e){
         System.err.println (e.getMessage());
      }
   }//end QueryExample
   
   public static void Query1(EmbeddedSQL esql){
      try{
         String query = "SELECT AVG(A.grade) FROM assign A WHERE A.id = ";
         System.out.print("\tEnter assignment id: ");
         String input = in.readLine();
         query += input;

         int rowCount = esql.executeQuery(query);
         System.out.println ("total row(s): " + rowCount);
      }catch(Exception e){
         System.err.println (e.getMessage());
      }
   }//end Query1

   public static void Query2(EmbeddedSQL esql){
      try{
         String query = "SELECT SUM(A.grade * AM.weight)::numeric / NULLIF(SUM(AM.weight), 0) " +
               "FROM assign A " +
               "JOIN assignment AM " +
               "ON A.pid = AM.pid " +
               "AND A.cid = AM.cid " +
               "AND A.sectionnumber = AM.sectionnumber " +
               "AND A.term = AM.term " +
               "AND A.id = AM.id " +
               "JOIN student S ON A.sid = S.sid " +
               "JOIN professor P ON A.pid = P.pid " +
               "JOIN course C ON A.cid = C.cid " +
               "JOIN teach T ON A.pid = T.pid AND A.cid = T.cid AND A.sectionnumber = T.sectionnumber AND A.term = T.term " +
               "JOIN department D ON T.dept = D.did " +
               "WHERE LOWER(S.name) = LOWER('";

         System.out.print("\tEnter student name: ");
         String input1 = in.readLine();
         query += input1 + "')";

         query += " AND LOWER(P.name) = LOWER('";
         System.out.print("\tEnter professor name: ");
         String input2 = in.readLine();
         query += input2 + "')";

         query += " AND LOWER(D.name) = LOWER('";
         System.out.print("\tEnter department name: ");
         String input6 = in.readLine();
         query += input6 + "')";

         query += " AND C.coursenumber = ";
         System.out.print("\tEnter course number: ");
         String input3 = in.readLine();
         query += input3;

         query += " AND A.sectionnumber = ";
         System.out.print("\tEnter course section number: ");
         String input4 = in.readLine();
         query += input4;

         query += " AND LOWER(A.term) = LOWER('";
         System.out.print("\tEnter course term: ");
         String input5 = in.readLine();
         query += input5 + "')";
         query += " AND A.grade IS NOT NULL";

         int rowCount = esql.executeQuery(query);
         System.out.println ("total row(s): " + rowCount);
      }catch(Exception e){
         System.err.println (e.getMessage());
      }
   }//end Query2

   public static void Query3(EmbeddedSQL esql){
      try{
         String query = "SELECT S.unitRequirement - (SELECT SUM(C.unit) as total_units FROM enroll E JOIN course C ON E.cid = C.cid) FROM student S WHERE S.sid = ";
         System.out.print("\tEnter student sid: ");
         String input = in.readLine();
         query += input;

         int rowCount = esql.executeQuery(query);
         System.out.println ("total row(s): " + rowCount);
      }catch(Exception e){
         System.err.println (e.getMessage());
      }
   }//end Query3

   public static void Query4(EmbeddedSQL esql){
      try{
         String query = "SELECT S.sid, S.name, D.name " +
                        "FROM student S, department D " +
                        "WHERE S.dept = D.did AND NOT EXISTS (" +
                           "SELECT * " +
                           "FROM teach T " +
                           "WHERE T.dept = S.dept AND NOT EXISTS (" +
                              "SELECT * " +
                              "FROM enroll E " +
                              "WHERE E.sid = S.sid AND E.cid = T.cid))";

         int rowCount = esql.executeQuery(query);
         System.out.println ("total row(s): " + rowCount);
      }catch(Exception e){
         System.err.println (e.getMessage());
      }
   }//end Query4

   public static void Query5(EmbeddedSQL esql){
      try{
         String query = "SELECT S.sid, S.name, A.grade " +
               "FROM student S " +
               "JOIN assign A ON S.sid = A.sid " +
               "JOIN professor P ON P.pid = A.pid " +
               "JOIN course C ON A.cid = C.cid " +
               "JOIN teach T ON A.pid = T.pid AND A.cid = T.cid AND A.sectionnumber = T.sectionnumber AND A.term = T.term " +
               "JOIN department D ON T.dept = D.did " +
               "WHERE LOWER(P.name) = LOWER('";
               
         System.out.print("\tEnter professor name: ");
         String input = in.readLine();
         query += input + "')";

         query += " AND LOWER(D.name) = LOWER('";
         System.out.print("\tEnter department name: ");
         String input6 = in.readLine();
         query += input6 + "') AND C.coursenumber = ";

         System.out.print("\tEnter course number: ");
         String input2 = in.readLine();
         query += input2 + " AND A.sectionnumber = ";

         System.out.print("\tEnter course section number: ");
         String input3 = in.readLine();
         query += input3 + " AND LOWER(A.term) = LOWER('";

         System.out.print("\tEnter course term: ");
         String input4 = in.readLine();
         query += input4 + "') AND A.id = ";

         System.out.print("\tEnter assignment id: ");
         String input5 = in.readLine();

         int rowCount = esql.executeQuery(query);
         System.out.println ("total row(s): " + rowCount);
      }catch(Exception e){
         System.err.println (e.getMessage());
      }
   }//end Query5

   public static void Query6(EmbeddedSQL esql){
      try{
         String query = "SELECT * FROM assign A WHERE A.turnindate = NULL AND A.sid = ";
         System.out.print("\tEnter student id: ");
         String input = in.readLine();
         query += input;

         int rowCount = esql.executeQuery(query);
         System.out.println ("total row(s): " + rowCount);
      }catch(Exception e){
         System.err.println (e.getMessage());
      }
   }//end Query6

   public static void Query7(EmbeddedSQL esql) {
   try {
      System.out.println("\t--- Update Record ---");
      System.out.println("\t1. professor (name)");
      System.out.println("\t2. course (coursenumber, unit)");
      System.out.println("\t3. department (name, manageby)");
      System.out.println("\t4. student (name, dept, unitrequirement)");
      System.out.println("\t5. teach (dept)");
      System.out.println("\t6. assignment (weight, duedate)");
      System.out.println("\t7. assign (grade, turnindate)");
      System.out.println("\t8. < EXIT");
      System.out.print("\tEnter table choice (1-8): ");
      int choice = Integer.parseInt(in.readLine());

      String query = null;
      switch (choice) {
         // professor: update name by pid
         case 1: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();
            if (esql.executeQuery("SELECT 1 FROM professor WHERE pid = " + pid) == 0) {
               System.out.println("\tError: Professor with pid " + pid + " does not exist.");
               break;
            }
            System.out.print("\tEnter new professor name: ");
            String name = in.readLine();
            query = "UPDATE professor SET name = '" + name + "' WHERE pid = " + pid;
            break;
         }
         // course: update coursenumber and unit by cid
         case 2: {
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();
            if (esql.executeQuery("SELECT 1 FROM course WHERE cid = " + cid) == 0) {
               System.out.println("\tError: Course with cid " + cid + " does not exist.");
               break;
            }
            System.out.print("\tEnter new course number: ");
            String coursenumber = in.readLine();
            System.out.print("\tEnter new course units: ");
            String unit = in.readLine();
            query = "UPDATE course SET coursenumber = " + coursenumber + ", unit = " + unit + " WHERE cid = " + cid;
            break;
         }
         // department: update name and manageby by did
         case 3: {
            System.out.print("\tEnter department did: ");
            String did = in.readLine();
            if (esql.executeQuery("SELECT 1 FROM department WHERE did = " + did) == 0) {
               System.out.println("\tError: Department with did " + did + " does not exist.");
               break;
            }
            System.out.print("\tEnter new department name: ");
            String name = in.readLine();
            System.out.print("\tEnter new manager pid: ");
            String manageBy = in.readLine();

            String nameCheck = "SELECT 1 FROM department WHERE LOWER(name) = LOWER('" + name + "') AND did != " + did;
            String worksinCheck = "SELECT 1 FROM worksin WHERE pid = " + manageBy + " AND did = " + did;

            if (esql.executeQuery(nameCheck) > 0) {
               System.out.println("\tError: Another department already uses name '" + name + "'.");
            } else if (esql.executeQuery(worksinCheck) == 0) {
               System.out.println("\tError: Professor " + manageBy + " does not work in department " + did + ".");
            } else {
               query = "UPDATE department SET name = '" + name + "', manageby = " + manageBy + " WHERE did = " + did;
            }
            break;
         }
         // student: update name, dept, unitrequirement by sid
         case 4: {
            System.out.print("\tEnter student sid: ");
            String sid = in.readLine();
            if (esql.executeQuery("SELECT 1 FROM student WHERE sid = " + sid) == 0) {
               System.out.println("\tError: Student with sid " + sid + " does not exist.");
               break;
            }
            System.out.print("\tEnter new student name: ");
            String name = in.readLine();
            System.out.print("\tEnter new department did: ");
            String dept = in.readLine();
            System.out.print("\tEnter new units requirement: ");
            String unitRequirement = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM department WHERE did = " + dept) == 0) {
               System.out.println("\tError: Department with did " + dept + " does not exist.");
            } else {
               query = "UPDATE student SET name = '" + name + "', dept = " + dept + ", unitrequirement = " + unitRequirement + " WHERE sid = " + sid;
            }
            break;
         }
         // teach: update dept by (pid, cid, sectionnumber, term)
         case 5: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();
            System.out.print("\tEnter course section number: ");
            String sectionnumber = in.readLine();
            System.out.print("\tEnter term: ");
            String term = in.readLine();

            String teachCheck = "SELECT 1 FROM teach WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "'";
            if (esql.executeQuery(teachCheck) == 0) {
               System.out.println("\tError: Teach record not found.");
               break;
            }

            System.out.print("\tEnter new department did: ");
            String dept = in.readLine();
            String worksinCheck = "SELECT 1 FROM worksin WHERE pid = " + pid + " AND did = " + dept;
            if (esql.executeQuery("SELECT 1 FROM department WHERE did = " + dept) == 0) {
               System.out.println("\tError: Department with did " + dept + " does not exist.");
            } else if (esql.executeQuery(worksinCheck) == 0) {
               System.out.println("\tError: Professor " + pid + " does not work in department " + dept + ".");
            } else {
               query = "UPDATE teach SET dept = " + dept + " WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "'";
            }
            break;
         }
         // assignment: update weight and duedate by (pid, cid, sectionnumber, term, id)
         case 6: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();
            System.out.print("\tEnter course section number: ");
            String sectionnumber = in.readLine();
            System.out.print("\tEnter term: ");
            String term = in.readLine();
            System.out.print("\tEnter assignment id: ");
            String id = in.readLine();

            String assignmentCheck = "SELECT 1 FROM assignment WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "' AND id = " + id;
            if (esql.executeQuery(assignmentCheck) == 0) {
               System.out.println("\tError: Assignment not found.");
               break;
            }

            System.out.print("\tEnter new weight: ");
            String weight = in.readLine();
            System.out.print("\tEnter new due date: ");
            String duedate = in.readLine();
            String dueSql;
            if (duedate == null || duedate.trim().isEmpty()) {
               dueSql = "NULL";
            } else {
               String cleanedDate = duedate.trim();
               try {
                  java.time.LocalDate.parse(cleanedDate);
                  dueSql = "'" + cleanedDate.replace("'", "''") + "'";
               } catch (java.time.format.DateTimeParseException ex) {
                  System.out.println("\tError: Invalid date format. Expected YYYY-MM-DD.");
                  query = null;
                  break;
               }
            }

            query = "UPDATE assignment SET weight = " + weight + ", duedate = " + dueSql + " WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "'" + " AND id = " + id;
            break;
         }
         // assign: update grade and turnindate by (pid, cid, sectionnumber, term, id, sid)
         case 7: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();
            System.out.print("\tEnter course section number: ");
            String sectionnumber = in.readLine();
            System.out.print("\tEnter term: ");
            String term = in.readLine();
            System.out.print("\tEnter assignment id: ");
            String id = in.readLine();
            System.out.print("\tEnter student sid: ");
            String sid = in.readLine();

            String check = "SELECT 1 FROM assign WHERE pid = " + pid +" AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "'" + " AND id = " + id + " AND sid = " + sid;
            if (esql.executeQuery(check) == 0) {
               System.out.println("\tError: Assignment record for student " + sid + " not found.");
               break;
            }

            System.out.print("\tEnter new grade: ");
            String grade = in.readLine();
            String gradeSql = grade.isEmpty() ? "NULL" : grade;
            System.out.print("\tEnter new turn in date: ");
            String turnin = in.readLine();

            String turninSql;
            if (turnin == null || turnin.isEmpty()) {
               turninSql = "NULL";
            } else {
               try {
                  java.time.LocalDate.parse(turnin);
                  turninSql = "'" + turnin + "'";
               } catch (java.time.format.DateTimeParseException ex) {
                  System.out.println("\tError: Turn-in date must be a valid date in YYYY-MM-DD format.");
                  query = null;
                  break;
               }
            }

            query = "UPDATE assign SET grade = " + gradeSql + ", turnindate = " + turninSql + " WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "'" + " AND id = " + id + " AND sid = " + sid;
            break;
         }
         case 8:
            break;
      }

      if (query != null) {
         esql.executeUpdate(query);
         System.out.println("\tRecord updated.");
      }
   } catch (Exception e) {
      System.err.println(e.getMessage());
   }
}

public static void Query8(EmbeddedSQL esql) {
   try {
      System.out.println("\t--- Delete Record ---");
      System.out.println("\t1. professor");
      System.out.println("\t2. course");
      System.out.println("\t3. department");
      System.out.println("\t4. worksin");
      System.out.println("\t5. student");
      System.out.println("\t6. teach");
      System.out.println("\t7. assignment");
      System.out.println("\t8. enroll");
      System.out.println("\t9. assign");
      System.out.println("\t10. < EXIT");
      System.out.print("\tEnter table choice (1-10): ");
      int choice = Integer.parseInt(in.readLine());

      String query = null;
      switch (choice) {
         // professor
         case 1: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM professor WHERE pid = " + pid) == 0) {
               System.out.println("\tError: A professor with pid " + pid + " does not exist.");
            } else if (esql.executeQuery("SELECT 1 FROM department WHERE manageby = " + pid) > 0) {
               System.out.println("\tError: Cannot delete professor " + pid + " because they manage a department.");
            } else if (esql.executeQuery("SELECT 1 FROM worksin WHERE pid = " + pid) > 0) {
               System.out.println("\tError: Cannot delete professor " + pid + " because they still have worksin records.");
            } else if (esql.executeQuery("SELECT 1 FROM teach WHERE pid = " + pid) > 0) {
               System.out.println("\tError: Cannot delete professor " + pid + " because they still have teaching records.");
            } else {
               query = "DELETE FROM professor WHERE pid = " + pid;
            }
            break;
         }
         // course
         case 2: {
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM course WHERE cid = " + cid) == 0) {
               System.out.println("\tError: A Course with cid " + cid + " does not exist.");
            } else if (esql.executeQuery("SELECT 1 FROM teach WHERE cid = " + cid) > 0) {
               System.out.println("\tError: Cannot delete course " + cid + " because it still have teaching records.");
            } else {
               query = "DELETE FROM course WHERE cid = " + cid;
            }
            break;
         }
         // department
         case 3: {
            System.out.print("\tEnter department did: ");
            String did = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM department WHERE did = " + did) == 0) {
               System.out.println("\tError: A Department with did " + did + " does not exist.");
            } else if (esql.executeQuery("SELECT 1 FROM worksin WHERE did = " + did) > 0) {
               System.out.println("\tError: Cannot delete department " + did + " because there are professors working in it.");
            } else if (esql.executeQuery("SELECT 1 FROM student WHERE dept = " + did) > 0) {
               System.out.println("\tError: Cannot delete department " + did + " because there are students in it.");
            } else if (esql.executeQuery("SELECT 1 FROM teach WHERE dept = " + did) > 0) {
               System.out.println("\tError: Cannot delete department " + did + " because it still have teaching records.");
            } else {
               boolean prevAutoCommit = esql._connection.getAutoCommit();
               try {
                  esql._connection.setAutoCommit(false);

                  esql.executeUpdate("DELETE FROM department WHERE did = " + did);
                  esql.executeUpdate("DELETE FROM worksin WHERE did = " + did);

                  esql._connection.commit();
                  System.out.println("\tDepartment and manager worksin record deleted.");
               } catch (Exception txEx) {
                  esql._connection.rollback();
                  throw txEx;
               } finally {
                  esql._connection.setAutoCommit(prevAutoCommit);
               }
            }
            break;
         }
         // works in
         case 4: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM worksin WHERE pid = " + pid + " AND cid = " + cid) == 0) {
               System.out.println("\tError: A works in relation with pid " + pid + " and cid" + cid + " does not exist.");
            }
            else {
               query = "DELETE FROM worksin WHERE pid = " + pid + " AND cid = " + cid;
            }
            break;            
         }
         // student
         case 5: {
            System.out.print("\tEnter student sid: ");
            String sid = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM student WHERE sid = " + sid) == 0) {
               System.out.println("\tError: A Student with sid " + sid + " does not exist.");
            } else if (esql.executeQuery("SELECT 1 FROM enroll WHERE sid = " + sid) > 0) {
               System.out.println("\tError: Cannot delete student " + sid + " because they are still enrolled in a course.");
            } else {
               query = "DELETE FROM student WHERE sid = " + sid;
            }
            break;
         }
         // teach
         case 6: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();
            System.out.print("\tEnter course section number: ");
            String sectionnumber = in.readLine();
            System.out.print("\tEnter term: ");
            String term = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM teach WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = " + term) == 0) {
               System.out.println("\tError: A Teach record with pid " + pid + " and cid " + cid + " and section number " + sectionnumber + " and term " + term + " does not exist.");
            } else if (esql.executeQuery("SELECT 1 FROM assignment WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = " + term) > 0) {
               System.out.println("\tError: Cannot delete teach record because it still contains assignments.");
            } else if (esql.executeQuery("SELECT 1 FROM enroll WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = " + term) > 0) {
               System.out.println("\tError: Cannot delete teach record because there are still students enrolled in it.");
            } else {
               query = "DELETE FROM teach WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = " + term;
            }
            break;
         }
         // assignment
         case 7: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();
            System.out.print("\tEnter course section number: ");
            String sectionnumber = in.readLine();
            System.out.print("\tEnter term: ");
            String term = in.readLine();
            System.out.print("\tEnter assignment id: ");
            String id = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM assignment WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = " + term + " AND id = " + id) == 0) {
               System.out.println("\tError: An Assignment record with pid " + pid + " and cid " + cid + " and section number " + sectionnumber + " and term " + term + " AND id = " + id + " does not exist.");
            } else if (esql.executeQuery("SELECT 1 FROM assign WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = " + term + " AND id = " + id) > 0) {
               System.out.println("\tError: Cannot delete assignment because it is still assigned to students.");
            } else {
               query = "DELETE FROM assignment WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = " + term + " AND id = " + id;
            }
            break;
         }
         // enroll
         case 8: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();
            System.out.print("\tEnter course section number: ");
            String sectionnumber = in.readLine();
            System.out.print("\tEnter term: ");
            String term = in.readLine();
            System.out.print("\tEnter student sid: ");
            String sid = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM enroll WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = " + term + " AND sid = " + sid) == 0) {
               System.out.println("\tError: A Enroll record with pid " + pid + " and cid " + cid + " and section number " + sectionnumber + " and term " + term + " AND sid = " + sid + " does not exist.");
            } else if (esql.executeQuery("SELECT 1 FROM assign WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = " + term + " AND sid = " + sid) > 0) {
               System.out.println("\tError: Cannot delete enrollment record because this student is still assigned an assignment.");
            } else {
               query = "DELETE FROM enroll WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = " + term + " AND sid = " + sid;
            }
            break;
         }
         // assign
         case 9: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();
            System.out.print("\tEnter course section number: ");
            String sectionnumber = in.readLine();
            System.out.print("\tEnter term: ");
            String term = in.readLine();
            System.out.print("\tEnter assignment id: ");
            String id = in.readLine();
            System.out.print("\tEnter student sid: ");
            String sid = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM assign WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = " + term + " AND id = " + id + " AND sid = " + sid) == 0) {
               System.out.println("\tError: An Assignment record with pid " + pid + " and cid " + cid + " and section number " + sectionnumber + " and term " + term + " AND id = " + id + " AND sid = " + sid + " does not exist.");
            } else {
               query = "DELETE FROM assign WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = " + term + " AND id = " + id + " AND sid = " + sid;
            }
            break;
         }
         case 10:
            break;
      }

      if (query != null) {
         esql.executeUpdate(query);
         System.out.println("\tRecord deleted.");
      }
   } catch (java.sql.SQLException sqlEx) {
      if ("23503".equals(sqlEx.getSQLState())) {
         System.out.println("\tError: Deletion blocked because other records still reference this entry.");
      } else {
         System.out.println("\tDatabase Error: " + sqlEx.getMessage());
      }
   } catch (Exception e) {
      System.out.println("\tError: " + e.getMessage());
   }
}

public static void Query9(EmbeddedSQL esql) {
   try {
      System.out.println("\t--- Search Records ---");
      System.out.println("\t1. professor (courses and departments)");
      System.out.println("\t2. course (offerings)");
      System.out.println("\t3. department (professors and manager)");
      System.out.println("\t4. student (enrolled courses)");
      System.out.println("\t5. assignment (ongoing)");
      System.out.println("\t6. enroll (roster)");
      System.out.println("\t7. grading");
      System.out.println("\t9. < EXIT");
      System.out.print("\tEnter table choice (1-9): ");
      int choice = Integer.parseInt(in.readLine());

      String query = null;
      switch (choice) {
         // print courses and departments
         case 1: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM professor WHERE pid = " + pid) == 0) {
               System.out.println("\tError: A professor with pid " + pid + " does not exist.");
            }
            System.out.println("\t1. Find courses taught by this professor");
            System.out.println("\t2. Find departments this professor works in");
            System.out.print("\tEnter table choice (1-2): ");
            int selection = Integer.parseInt(in.readLine());

            switch (selection) {
               case 1: {
                  query = "SELECT * FROM teach T WHERE T.pid = " + pid;
               }
               case 2: {
                  query = "SELECT D.name FROM worksin W, department D WHERE W.pid = " + pid;
               }
            }
            break;
         }
         // print offerings
         case 2: {
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM course WHERE cid = " + cid) == 0) {
               System.out.println("\tError: A course with cid " + cid + " does not exist.");
            }
            System.out.print("\tEnter term to find courses offered: ");
            String term = in.readLine();

            query = "SELECT * FROM teach T WHERE T.cid = " + cid + " AND term = '" + term + "'";
            break;
         }
         // print professors and manager
         case 3: {
            System.out.print("\tEnter department did: ");
            String did = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM department WHERE did = " + did) == 0) {
               System.out.println("\tError: A department with did " + did + " does not exist.");
            }

            System.out.println("\t1. List all professors in this department");
            System.out.println("\t2. List department manager");
            System.out.print("\tEnter table choice (1-2): ");
            int selection = Integer.parseInt(in.readLine());

            switch (selection) {
               case 1: {
                  query = "SELECT P.pid, P.name FROM worksin W, professor P WHERE W.did = " + did;
               }
               case 2: {
                  query = "SELECT P.pid, P.name FROM worksin W, professor P WHERE W.did = " + did + " AND manageby = P.pid" ;
               }
            }
            break;
         }
         // print enroll
         case 4: {
            System.out.print("\tEnter student sid: ");
            String sid = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM student WHERE sid = " + sid) == 0) {
               System.out.println("\tError: A student with sid " + sid + " does not exist.");
            }

            query = "SELECT * FROM enroll E WHERE E.sid = " + sid;
            break;
         }
         // print assignments
         case 5: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();
            System.out.print("\tEnter course section number: ");
            String sectionnumber = in.readLine();
            System.out.print("\tEnter term: ");
            String term = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM assignment WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "'") == 0) {
               System.out.println("\tError: An assignment in this course does not exist.");
            }

            System.out.println("\t1. List all assignments in this course");
            System.out.println("\t2. List ongoing assignments");
            System.out.print("\tEnter table choice (1-2): ");
            int selection = Integer.parseInt(in.readLine());

            switch (selection) {
               case 1: {
                  query = "SELECT * FROM assignment A WHERE A.pid = " + pid + " AND A.cid = " + cid + " AND A.sectionnumber = " + sectionnumber + " AND A.term = '" + term + "'";
               }
               case 2: {
                  java.time.LocalDate currentDate = java.time.LocalDate.now();
                  query = "SELECT * FROM assignment A WHERE A.pid = " + pid + " AND A.cid = " + cid + " AND A.sectionnumber = " + sectionnumber + " AND A.term = '" + term + "' AND A.duedate >= '" + currentDate + "'";
               }
            }
            break;
         }
         // print roster
         case 6: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();
            System.out.print("\tEnter course section number: ");
            String sectionnumber = in.readLine();
            System.out.print("\tEnter term: ");
            String term = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM enroll WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "'") == 0) {
               System.out.println("\tError: A roster for this course does not exist.");
            }

            query = "SELECT S.sid, S.name FROM enroll E, student S WHERE E.sid = S.sid AND E.pid = " + pid + " AND E.cid = " + cid + " AND E.sectionnumber = " + sectionnumber + " AND E.term = '" + term + "'";
            break;
         }
         // list ungraded assignments
         case 7: {
            System.out.print("\tEnter professor pid: ");
            String pid = in.readLine();
            System.out.print("\tEnter course cid: ");
            String cid = in.readLine();
            System.out.print("\tEnter course section number: ");
            String sectionnumber = in.readLine();
            System.out.print("\tEnter term: ");
            String term = in.readLine();

            if (esql.executeQuery("SELECT 1 FROM assign WHERE pid = " + pid + " AND cid = " + cid + " AND sectionnumber = " + sectionnumber + " AND term = '" + term + "' AND grade IS NULL AND turnindate IS NOT NULL") == 0) {
               System.out.println("\tError: All turned in assignments for this course are graded.");
            }

            query = "SELECT S.sid, S.name, A.id FROM assign A, student S WHERE A.sid = S.sid AND A.pid = " + pid + " AND A.cid = " + cid + " AND A.sectionnumber = " + sectionnumber + " AND A.term = '" + term + "' AND A.grade IS NULL AND A.turnindate IS NOT NULL";
            break;
         }
         case 9:
            break;
      }
      if (query != null) {
         int rowCount = esql.executeQuery(query);
         System.out.println("Total row(s): " + rowCount);
      }
   } catch (Exception e) {
      System.err.println(e.getMessage());
   }
   
}

}//end EmbeddedSQL
