# StockFlow Backend

Multi-tenant Inventory and Order Management System built with Java 21, Spring Boot 3, Spring Data JPA, Spring Security (JWT), PostgreSQL, and Flyway.

## Local Toolchain

If Java 21 and Maven were installed to `~/.local/tools`, add them to your shell profile (`~/.bashrc`):

```bash
export JAVA_HOME="$HOME/.local/tools/jdk-21.0.13.1+2"
export PATH="$JAVA_HOME/bin:$HOME/.local/tools/apache-maven-3.9.9/bin:$PATH"
```

## PostgreSQL Local Setup

Create the local development and test databases plus a dedicated application role:

```sql
CREATE USER stockflow_user WITH PASSWORD 'stockflow_dev_pass';
CREATE DATABASE stockflow OWNER stockflow_user;
CREATE DATABASE stockflow_test OWNER stockflow_user;
GRANT ALL PRIVILEGES ON DATABASE stockflow TO stockflow_user;
GRANT ALL PRIVILEGES ON DATABASE stockflow_test TO stockflow_user;
```

## Environment Variables

Copy `.env.example` to `.env` (never commit `.env`) or export variables in your shell:

```bash
export DB_USERNAME=stockflow_user
export DB_PASSWORD=stockflow_dev_pass
```

## Running & Verifying

```bash
./mvnw test-compile
./mvnw spring-boot:run
```

Flyway migrations in `src/main/resources/db/migration/` execute automatically on startup and Hibernate validates the schema (`ddl-auto: validate`).
