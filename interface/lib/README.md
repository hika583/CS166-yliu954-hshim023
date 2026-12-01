# PostgreSQL JDBC driver

`postgresql-42.7.15.jar` is the Java 8+ driver from:
https://jdbc.postgresql.org/download/

SHA-256: `9776fca62dfc84f312d5c1aff9791f6f3cf56d518a8eca4a3a8dca7a95ef8881`

The driver license and dependency licenses are included under `META-INF` in the JAR.
The old Lab 6 `pg73jdbc3.jar` is kept for reference; it uses protocol 2.0 and
cannot connect to the local PostgreSQL 17 test server. Set `JDBC_JAR` to use a
different driver if the course server needs one.
