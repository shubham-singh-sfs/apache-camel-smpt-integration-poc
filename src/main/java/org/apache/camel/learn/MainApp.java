package org.apache.camel.learn;

import org.apache.camel.BindToRegistry;
import org.apache.camel.CamelConfiguration;
import org.apache.camel.PropertyInject;
import org.apache.camel.main.Main;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;

/**
 * Starts the SFTP to MongoDB integration.
 */
public class MainApp {

    public static void main(String... args) throws Exception {
        Main main = new Main();
        main.configure().addConfiguration(MongoConfig.class);
        main.configure().addRoutesBuilder(new MyRouteBuilder());
        main.run(args);
    }

    /**
     * Registers the "mongoClient" bean used by the mongodb: endpoint.
     */
    public static class MongoConfig implements CamelConfiguration {

        @PropertyInject("mongodb.uri")
        private String mongoUri;

        @BindToRegistry(value = "mongoClient", destroyMethod = "close")
        public MongoClient mongoClient() {
            return MongoClients.create(mongoUri);
        }
    }

}
