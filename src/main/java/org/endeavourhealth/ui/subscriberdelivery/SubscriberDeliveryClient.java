package org.endeavourhealth.ui.subscriberdelivery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.endeavourhealth.common.config.ConfigManager;
import org.endeavourhealth.core.database.dal.audit.models.LastDataInSubscriber;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * Calls vhp-subscriber's admin API ({@code /vhp-subscriber/api/subscribers...}) for the "Subscriber Delivery" pages and
 * for the "last data" of subscribers delivered by it.
 *
 * <p>It sends <b>the signed-in user's own token</b>, not a service token, so that vhp-subscriber checks that user's
 * roles and records their name against every action. Config row {@code vhp-subscriber} (app_id dds-ui):
 * {@code {"url": "https://host:8443/vhp-subscriber", "timeout-seconds": 30}}.</p>
 */
public class SubscriberDeliveryClient {

    private static final Logger LOG = LoggerFactory.getLogger(SubscriberDeliveryClient.class);
    static final String CONFIG_ID = "vhp-subscriber";
    private static final ObjectMapper JSON = new ObjectMapper();

    /** What vhp-subscriber answered, passed back to the browser as it is. */
    public record Answer(int status, String body) {
    }

    /** vhp-subscriber isn't set up for the DDS UI, or can't be reached. */
    public static class NotAvailable extends Exception {
        public NotAvailable(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static volatile SubscriberDeliveryClient instance;

    private final HttpClient http;
    private final String baseUrl;
    private final Duration timeout;

    public SubscriberDeliveryClient(HttpClient http, String baseUrl, Duration timeout) {
        this.http = http;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.timeout = timeout;
    }

    /** From the config row; read again if it wasn't there before. */
    public static SubscriberDeliveryClient get() throws NotAvailable {
        SubscriberDeliveryClient client = instance;
        if (client != null) {
            return client;
        }
        JsonNode config;
        try {
            config = ConfigManager.getConfigurationAsJson(CONFIG_ID);
        } catch (Exception ex) {
            throw new NotAvailable("Couldn't read the '" + CONFIG_ID + "' config row (app_id dds-ui)", ex);
        }
        if (config == null || config.path("url").asText("").isBlank()) {
            throw new NotAvailable("vhp-subscriber isn't set up for the DDS UI: add a config row '" + CONFIG_ID
                    + "' (app_id dds-ui) with {\"url\": \"https://<host>:8443/vhp-subscriber\"}", null);
        }
        client = new SubscriberDeliveryClient(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
                config.get("url").asText(), Duration.ofSeconds(config.path("timeout-seconds").asLong(30)));
        instance = client;
        return client;
    }

    /** Tests. */
    public static void initialise(SubscriberDeliveryClient client) {
        instance = client;
    }

    /**
     * @param path          below {@code /api/}, e.g. {@code subscribers/7/bundles?state=staged}
     * @param authorization the browser's {@code Authorization} header, as it came
     * @param body          JSON for POST and PUT, else null
     */
    public Answer call(String method, String path, String authorization, String body) throws NotAvailable {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/" + path)).timeout(timeout)
                .header("Accept", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        try {
            HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            return new Answer(response.statusCode(), response.body());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new NotAvailable("Interrupted while calling vhp-subscriber", ex);
        } catch (Exception ex) {
            throw new NotAvailable("vhp-subscriber can't be reached at " + baseUrl + " (" + ex.getClass().getSimpleName() + ")", ex);
        }
    }

    /**
     * The newest exchange per publisher that the subscriber has, in the audit model's shape, for the Subscribers page.
     *
     * @param subscriberConfigName set on each, as the data_generator copy does
     */
    public List<LastDataInSubscriber> lastData(int subscriberId, String subscriberConfigName, String authorization) throws NotAvailable {
        Answer answer = call("GET", "subscribers/" + subscriberId + "/lastData", authorization, null);
        if (answer.status() != 200) {
            throw new NotAvailable("vhp-subscriber answered HTTP " + answer.status() + " for subscriber " + subscriberId + ": " + errorOf(answer), null);
        }
        List<LastDataInSubscriber> result = new ArrayList<>();
        try {
            for (JsonNode n : JSON.readTree(answer.body())) {
                LastDataInSubscriber d = new LastDataInSubscriber();
                d.setSubscriberConfigName(subscriberConfigName);
                d.setServiceId(uuid(n, "serviceId"));
                d.setSystemId(uuid(n, "systemId"));
                d.setExchangeId(uuid(n, "exchangeId"));
                d.setExtractDate(date(n, "extractDate"));
                d.setExtractCutoff(date(n, "extractCutoff"));
                d.setWrittenDate(date(n, "writtenAt"));
                result.add(d);
            }
        } catch (Exception ex) {
            throw new NotAvailable("vhp-subscriber's last data for subscriber " + subscriberId + " couldn't be read", ex);
        }
        return result;
    }

    /** The {@code error} of a JSON answer, or the start of the body. */
    public static String errorOf(Answer answer) {
        try {
            JsonNode error = JSON.readTree(answer.body()).path("error");
            if (error.isTextual()) {
                return error.asText();
            }
        } catch (Exception ignored) {
            //not JSON
        }
        String body = answer.body() == null ? "" : answer.body().strip();
        return body.length() > 200 ? body.substring(0, 200) + "..." : body;
    }

    private static UUID uuid(JsonNode n, String field) {
        String s = n.path(field).asText("");
        return s.isEmpty() ? null : UUID.fromString(s);
    }

    private static Date date(JsonNode n, String field) {
        String s = n.path(field).asText("");
        return s.isEmpty() ? null : Date.from(Instant.parse(s));
    }

    public String baseUrl() {
        return baseUrl;
    }

    static void log(String message, Exception ex) {
        LOG.warn(message, ex);
    }
}
