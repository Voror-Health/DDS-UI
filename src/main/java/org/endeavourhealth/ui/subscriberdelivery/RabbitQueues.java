package org.endeavourhealth.ui.subscriberdelivery;

import com.fasterxml.jackson.databind.JsonNode;
import org.endeavourhealth.core.queueing.RabbitConfig;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

/**
 * A subscriber's own queue on RabbitMQ, through the management API (as Routing Config's "Synchronise" does, but for
 * this one queue only: the other bindings are left alone). The queue is durable and bound to the subscriber exchange
 * with its route key, like the queues Synchronise declares.
 */
public class RabbitQueues {

    private static volatile RabbitQueues instance;

    private final HttpClient http;
    private final String baseUrl;
    private final String authorization;

    public RabbitQueues(HttpClient http, String baseUrl, String username, String password) {
        this.http = http;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.authorization = "Basic " + Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    /** The first management node of the {@code rabbit} config row. */
    public static RabbitQueues get() {
        RabbitQueues q = instance;
        if (q != null) {
            return q;
        }
        RabbitConfig c = RabbitConfig.getInstance();
        String node = c.getManagementNodes().split(" *, *")[0];
        q = new RabbitQueues(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
                c.getManagementProtocol() + "://" + node, c.getUsername(), c.getPassword());
        instance = q;
        return q;
    }

    /** Tests. */
    public static void initialise(RabbitQueues q) {
        instance = q;
    }

    /** @return null if it is declared and bound, else what's missing */
    public String problem(String exchange, String queue, String routeKey) throws Exception {
        HttpResponse<String> q = send("GET", "/api/queues/%2f/" + enc(queue), null);
        if (q.statusCode() == 404) {
            return "The queue " + queue + " isn't declared.";
        }
        check(q, "read the queue " + queue);
        HttpResponse<String> b = send("GET", "/api/bindings/%2f/e/" + enc(exchange) + "/q/" + enc(queue), null);
        if (b.statusCode() == 404) {
            return "The exchange " + exchange + " doesn't exist.";
        }
        check(b, "read the bindings of " + queue);
        for (JsonNode binding : SetupRows.JSON.readTree(b.body())) {
            if (routeKey.equals(binding.path("routing_key").asText())) {
                return null;
            }
        }
        return "The queue " + queue + " isn't bound to " + exchange + " with route key " + routeKey + ".";
    }

    /** Declares the queue (durable) and binds it. Safe to repeat. */
    public void declareAndBind(String exchange, String queue, String routeKey) throws Exception {
        check(send("PUT", "/api/queues/%2f/" + enc(queue), "{\"durable\":true,\"auto_delete\":false}"), "declare the queue " + queue);
        check(send("POST", "/api/bindings/%2f/e/" + enc(exchange) + "/q/" + enc(queue),
                "{\"routing_key\":" + SetupRows.JSON.writeValueAsString(routeKey) + "}"), "bind " + queue + " to " + exchange);
    }

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        HttpRequest.Builder r = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(20))
                .header("Authorization", authorization).header("Accept", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) {
            r.header("Content-Type", "application/json");
        }
        return http.send(r.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void check(HttpResponse<String> response, String what) throws Exception {
        if (response.statusCode() / 100 != 2) {
            throw new Exception("RabbitMQ couldn't " + what + ": HTTP " + response.statusCode());
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
