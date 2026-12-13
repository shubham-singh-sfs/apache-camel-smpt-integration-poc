package org.apache.camel.learn;

import java.util.Date;

import org.apache.camel.Exchange;
import org.apache.camel.Message;
import org.apache.camel.builder.RouteBuilder;
import org.bson.Document;

/**
 * Polls the SFTP server (atmoz/sftp from docker-compose) and stores every file in MongoDB.
 */
public class MyRouteBuilder extends RouteBuilder {

    @Override
    public void configure() {
        // Processed files are moved to upload/.done (failed ones to upload/.error) so they are
        // not inserted again after a restart.
        from("sftp://{{sftp.username}}@{{sftp.host}}:{{sftp.port}}/{{sftp.directory}}"
                + "?password=RAW({{sftp.password}})"
                + "&delay={{sftp.delay}}"
                + "&move=.done"
                + "&moveFailed=.error"
                + "&readLock=changed"
                + "&strictHostKeyChecking=no"
                + "&useUserKnownHostsFile=false")
            .routeId("sftp-to-mongodb")
            .autoStartup("{{sftp.enabled}}")
            .log("Received file ${header.CamelFileName} (${header.CamelFileLength} bytes)")
            .process(this::toMongoDocument)
            .to("mongodb:mongoClient?database={{mongodb.database}}"
                + "&collection={{mongodb.collection}}&operation=insert")
            .log("Stored ${header.CamelFileName} in MongoDB with _id ${header.CamelMongoOid}");
    }

    private void toMongoDocument(Exchange exchange) {
        Message in = exchange.getMessage();
        Document doc = new Document()
            .append("fileName", in.getHeader(Exchange.FILE_NAME, String.class))
            .append("size", in.getHeader(Exchange.FILE_LENGTH, Long.class))
            .append("lastModified", in.getHeader(Exchange.FILE_LAST_MODIFIED, Date.class))
            .append("receivedAt", new Date())
            .append("content", parseContent(in.getBody(String.class)));
        in.setBody(doc);
    }

    /**
     * JSON files are stored as real MongoDB objects/arrays (queryable fields),
     * anything else (or invalid JSON) is stored as plain text.
     */
    private Object parseContent(String text) {
        String trimmed = text == null ? "" : text.strip();
        try {
            if (trimmed.startsWith("{")) {
                return Document.parse(trimmed);
            }
            if (trimmed.startsWith("[")) {
                return Document.parse("{\"v\":" + trimmed + "}").get("v");
            }
        } catch (RuntimeException e) {
            log.warn("Content looks like JSON but could not be parsed, storing as text: {}", e.getMessage());
        }
        return text;
    }

}
