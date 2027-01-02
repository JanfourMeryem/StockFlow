# KAN-13 test coverage

Run Maven Wrapper verify on Java 21. Set STOCKFLOW_POSTGRES_TEST=true and provide DB_URL, DB_USERNAME and DB_PASSWORD for a disposable PostgreSQL database to include the six PostgreSQL integration tests.

~~~powershell
$env:STOCKFLOW_POSTGRES_TEST = 'true'
.\mvnw.cmd verify
~~~

JaCoCo writes HTML, XML and CSV reports in target/site/jacoco. The report measures the application classes exercised by JUnit and the in-process Spring Boot integration tests. The KAN-14 browser scenarios run against an external application and do not contribute to this report.
