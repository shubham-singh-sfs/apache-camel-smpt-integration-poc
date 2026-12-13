# SFTP to MongoDB with Apache Camel

A small proof of concept that uses [Apache Camel](https://camel.apache.org/what-is-apache-camel/) to pick up files from an SFTP server and save each one as a document in MongoDB.

**Repository:** https://github.com/shubham-singh-sfs/apache-camel-smpt-integration-poc

```text
 SFTP server            Camel route                        MongoDB
 /upload/*.json  ──▶  log ─▶ build document ─▶ insert  ──▶  camel.sftp_files
        │
        └── processed files moved to /upload/.done  (failures to /upload/.error)
```

## What is Apache Camel?

Apache Camel is an open-source integration framework for connecting systems and moving data between them. It ships with 350+ ready-made components (Kafka, JMS, REST, JDBC, MongoDB, SFTP, AWS, and many more). You describe where data comes from, what happens to it and where it goes, and Camel takes care of the connections, retries, error handling and data conversion.

Camel is a **Java library, not a server**. You add it to a Java application, the way Express is a library you add to a Node.js app. This project runs it with plain **Camel Main** (no Spring Boot or Quarkus), started from `MainApp`.

## How this project works

### The route

The whole integration is one route in [`MyRouteBuilder.java`](src/main/java/org/apache/camel/learn/MyRouteBuilder.java):

```java
from("sftp://{{sftp.username}}@{{sftp.host}}:{{sftp.port}}/{{sftp.directory}}"
        + "?password=RAW({{sftp.password}})&delay={{sftp.delay}}"
        + "&move=.done&moveFailed=.error&readLock=changed"
        + "&strictHostKeyChecking=no&useUserKnownHostsFile=false")
    .routeId("sftp-to-mongodb")
    .log("Received file ${header.CamelFileName} (${header.CamelFileLength} bytes)")
    .process(this::toMongoDocument)
    .to("mongodb:mongoClient?database={{mongodb.database}}"
        + "&collection={{mongodb.collection}}&operation=insert")
    .log("Stored ${header.CamelFileName} in MongoDB with _id ${header.CamelMongoOid}");
```

Read it top to bottom: **SFTP → log → convert → MongoDB → log**.

| Step | What it does |
|------|--------------|
| `from("sftp://…")` | Polls the `upload` folder every 5 seconds (`delay`). `readLock=changed` waits until a file has finished uploading. |
| `move=.done` / `moveFailed=.error` | After processing, the file is moved out of the way so it isn't inserted again after a restart. |
| `.process(this::toMongoDocument)` | Turns the file into a MongoDB document (see below). |
| `.to("mongodb:mongoClient?…")` | Inserts the document using the `mongoClient` bean. |

### What gets stored

Each file becomes one document in `camel.sftp_files`:

```json
{
  "fileName": "manual.json",
  "size": 27,
  "lastModified": "2026-12-10T18:23:00Z",
  "receivedAt": "2026-12-10T18:23:05Z",
  "content": { "name": "Shubham" }
}
```

If the file is valid JSON (an object or array), `content` is stored as a real MongoDB object, so you can query fields like `content.name`. Anything else, including invalid JSON, is stored as plain text.

### Camel concepts, mapped to this project

| Concept | In this project |
|---------|-----------------|
| **Endpoint** / **URI** (`component:resource?options`) | `sftp://shubham@localhost:2222/upload?…` and `mongodb:mongoClient?database=camel&…` |
| **Component** | `sftp` (from `camel-ftp`) and `mongodb` (from `camel-mongodb`) |
| **Route** | `sftp-to-mongodb`: `from(sftp)` → log → process → `to(mongodb)` |
| **Message** | Body = the file content; headers = `CamelFileName`, `CamelFileLength`, … |
| **Exchange** | One per file picked up; carries the message through the route and records any error |
| **Processor** | `toMongoDocument()`: our custom logic that builds the document |
| **CamelContext** | Created by `Main` in `MainApp`; holds the route, endpoints and the `mongoClient` bean |
| **Property placeholders** | `{{sftp.host}}` etc. are read from `application.properties` |

## Project layout

```text
.
├── docker-compose.yml          # local SFTP (atmoz/sftp) and MongoDB containers
├── pom.xml                     # Camel 4.20 BOM: camel-main, camel-ftp, camel-mongodb, log4j2
├── sftp-data/                  # mounted as /home/shubham/upload on the SFTP server
└── src/main
    ├── java/org/apache/camel/learn
    │   ├── MainApp.java        # starts Camel Main, registers the mongoClient bean
    │   └── MyRouteBuilder.java # the SFTP → MongoDB route
    └── resources
        ├── application.properties  # SFTP and MongoDB settings
        └── log4j2.properties       # console logging (INFO)
```

## Running it

**Prerequisites:** JDK 17+, Maven, Docker.

1. Clone the repository:

   ```bash
   git clone https://github.com/shubham-singh-sfs/apache-camel-smpt-integration-poc.git
   cd apache-camel-smpt-integration-poc
   ```

2. Start SFTP and MongoDB:

   ```bash
   docker compose up -d
   ```

3. Run the integration:

   ```bash
   mvn camel:run
   ```

4. Drop a file into `sftp-data/` (for example `order.json`). Within a few seconds the log shows `Stored order.json in MongoDB with _id …` and the file moves to `sftp-data/.done/`.

5. Check MongoDB:

   ```bash
   docker compose exec mongodb mongosh camel --eval "db.sftp_files.find()"
   ```

## Configuration

All settings are in [`application.properties`](src/main/resources/application.properties):

| Property | Default | Meaning |
|----------|---------|---------|
| `sftp.enabled` | `true` | Set to `false` to keep the route from starting |
| `sftp.host` / `sftp.port` | `localhost` / `2222` | SFTP server (port 2222 maps to 22 in Docker) |
| `sftp.username` / `sftp.password` | `shubham` / `pass123` | Local test credentials from `docker-compose.yml` |
| `sftp.directory` | `upload` | Folder to poll |
| `sftp.delay` | `5000` | Poll interval in milliseconds |
| `mongodb.uri` | `mongodb://localhost:27017` | MongoDB connection string |
| `mongodb.database` / `mongodb.collection` | `camel` / `sftp_files` | Where documents go |

The credentials are for the local Docker setup only. Don't reuse them anywhere real.

## Learn more

- [What is Apache Camel?](https://camel.apache.org/what-is-apache-camel/)
- [Getting Started guide](https://camel.apache.org/manual/getting-started.html)
- [Component catalog](https://camel.apache.org/components/next/): [SFTP](https://camel.apache.org/components/next/sftp-component.html), [MongoDB](https://camel.apache.org/components/next/mongodb-component.html)
- [Enterprise Integration Patterns](https://camel.apache.org/components/next/eips/enterprise-integration-patterns.html)
- Other runtimes: [Camel CLI](https://camel.apache.org/manual/camel-jbang.html), [Spring Boot](https://camel.apache.org/camel-spring-boot/latest/), [Quarkus](https://camel.apache.org/camel-quarkus/latest/)
