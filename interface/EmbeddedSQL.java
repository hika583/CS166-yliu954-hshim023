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
            System.out.println("6. Find all professors who work in a department");
            System.out.println("9. < EXIT");

            switch (readChoice()){
               case 0: QueryExample(esql); break;
               case 1: Query1(esql); break;
               case 2: Query2(esql); break;
               case 3: Query3(esql); break;
               case 4: Query4(esql); break;
               case 5: Query5(esql); break;
               case 6: Query6(esql); break;
               case 9: keepon = false; break;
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
               System.out.print("\tEnter term: ");
               String term = in.readLine();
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
               System.out.print("\tEnter assignment due date: ");
               String duedate = in.readLine(); 
               String dueSql = duedate.trim().isEmpty() ? "NULL" : "'" + duedate.trim() + "'";           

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
         String query = "SELECT P.pid, P.name FROM professor P JOIN worksIn W ON P.pid = W.pid JOIN department D ON W.did = D.did WHERE LOWER(D.name) = LOWER('";
         System.out.print("\tEnter department name: ");
         String input = in.readLine();
         query += input + "')";

         int rowCount = esql.executeQuery(query);
         System.out.println ("total row(s): " + rowCount);
      }catch(Exception e){
         System.err.println (e.getMessage());
      }
   }//end Query6

}//end EmbeddedSQL
