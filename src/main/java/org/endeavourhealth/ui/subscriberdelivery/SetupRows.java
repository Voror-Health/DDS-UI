package org.endeavourhealth.ui.subscriberdelivery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * The config rows a subscriber delivered by vhp-subscriber needs, as the set-up page writes them (vhp-subscriber README
 * "Adding a subscriber"; vhp-demo's lib/subscriber.py does the same by script). Pure functions over the rows' text, so
 * they can be tested without a config DB.
 */
public final class SetupRows {

    static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    public static final String DELIVERY = "vhp-subscriber";
    public static final String SUBSCRIBER_APP_ID = "db_subscriber";
    public static final String TRANSFORM_PREFIX = "db_subscriber_transform:";
    public static final String READER_APP_ID = "queuereader";
    /** A route key becomes part of a queue name and a reader's config id. */
    public static final Pattern ROUTE_KEY = Pattern.compile("[A-Za-z][A-Za-z0-9]{0,29}");
    public static final Pattern COHORT = Pattern.compile("[a-z_]{1,50}");

    private SetupRows() {
    }

    // ---------------------------------------------------------------- db_subscriber:<name>

    /** The form's fields for the subscriber's own row. */
    public record SubscriberForm(String cohortType, boolean pseudonymised, boolean excludeTestPatients, String description) {
    }

    /**
     * The db_subscriber row: Compass v2, delivered by vhp-subscriber under {@code id}. Fields of an existing row that the
     * form doesn't cover (excluded_nhs_number_regex, say) are kept.
     */
    public static String subscriberRow(String existing, int id, SubscriberForm form) {
        if (form.cohortType() == null || !COHORT.matcher(form.cohortType()).matches()) {
            throw new IllegalArgumentException("cohort_type must be lower-case letters and _ (e.g. all_patients)");
        }
        ObjectNode row = JSON.createObjectNode();
        if (existing != null && !existing.isBlank()) {
            JsonNode old = read(existing, "the existing db_subscriber row");
            if (old.isObject()) {
                row.setAll((ObjectNode) old);
            }
            String type = old.path("subscriber_type").asText("compass_v2");
            if (!type.equals("compass_v2")) {
                throw new IllegalArgumentException("The existing row's subscriber_type is " + type + ": vhp-subscriber delivers Compass v2 only");
            }
            JsonNode oldId = old.path("remote_subscriber_id");
            if (!oldId.isMissingNode() && !oldId.isNull() && oldId.asInt() != id) {
                throw new IllegalArgumentException("The existing row already has remote_subscriber_id " + oldId.asText()
                        + ": it belongs to another delivery. Pick another config name.");
            }
        }
        row.put("subscriber_type", "compass_v2");
        row.put("cohort_type", form.cohortType());
        row.put("pseudonymised", form.pseudonymised());
        row.put("exclude_test_patients", form.excludeTestPatients());
        row.put("remote_subscriber_id", id);
        row.put("delivery", DELIVERY);
        if (form.description() != null && !form.description().isBlank()) {
            row.put("description", form.description().strip());
        }
        return write(row);
    }

    /** What's wrong with the db_subscriber row for this subscriber, or empty if it's right. */
    public static Optional<String> subscriberRowProblem(String row, int id) {
        if (row == null) {
            return Optional.of("There's no db_subscriber row yet.");
        }
        JsonNode r;
        try {
            r = JSON.readTree(row);
        } catch (Exception ex) {
            return Optional.of("The db_subscriber row isn't valid JSON.");
        }
        if (!"compass_v2".equals(r.path("subscriber_type").asText())) {
            return Optional.of("subscriber_type is '" + r.path("subscriber_type").asText() + "', not compass_v2.");
        }
        if (r.path("remote_subscriber_id").asInt(-1) != id) {
            return Optional.of("remote_subscriber_id is " + r.path("remote_subscriber_id").asText("missing") + ", not " + id + ".");
        }
        if (!DELIVERY.equals(r.path("delivery").asText())) {
            return Optional.of("\"delivery\" isn't \"vhp-subscriber\", so the queue reader would send its data to DataGenerator.");
        }
        return Optional.empty();
    }

    // ---------------------------------------------------------------- db_subscriber_transform:<name>

    /** The transform's database for a subscriber: its id maps. */
    public static String transformDatabase(String configName) {
        return "subscriber_transform_" + configName;
    }

    /**
     * The transform row, copied from another Compass subscriber's (same server and user) with its database name changed.
     *
     * @param transformRows config_id to text of the global db_subscriber_transform:* rows
     */
    public static String transformRow(Map<String, String> transformRows, String configName) {
        for (Map.Entry<String, String> e : new TreeMap<>(transformRows).entrySet()) {
            String other = e.getKey().substring(TRANSFORM_PREFIX.length());
            if (other.equals(configName)) {
                continue;
            }
            String oldDb = transformDatabase(other);
            if (e.getValue().contains(oldDb)) {
                return e.getValue().replace(oldDb, transformDatabase(configName));
            }
        }
        throw new IllegalArgumentException("There is no other subscriber's db_subscriber_transform row (naming its database"
                + " subscriber_transform_<name>) to copy. Add the row in Config Manager instead: app_id global, config_id "
                + TRANSFORM_PREFIX + configName);
    }

    // ---------------------------------------------------------------- routing

    /** A routing entry that sends the subscriber's batches to its own queue. */
    public record Route(String exchange, String routeKey, int index, boolean first) {
        public String queue() {
            return exchange + "-" + routeKey;
        }
    }

    /** The routing header the transform puts on a subscriber batch: what the entries' regexes are matched against. */
    static String header(String configName) {
        return "{\"endpoint\":\"" + configName + "\"}";
    }

    /**
     * The subscriber exchange: the one the routings send subscriber batches through (VhpSubscriber on VHP systems,
     * EdsSubscriber on old ones).
     */
    public static String subscriberExchange(String routings) {
        for (JsonNode r : routingsArray(routings)) {
            String name = r.path("exchangeName").asText("");
            if (name.matches(".*Subscriber.*")) {
                return name;
            }
        }
        return "VhpSubscriber";
    }

    /**
     * The entry that routes this subscriber's batches, if any. {@code first} says whether it's the first entry of the
     * exchange that matches them: only then does it decide where they go.
     */
    public static Optional<Route> route(String routings, String configName) {
        String exchange = subscriberExchange(routings);
        String header = header(configName);
        String quoted = Pattern.quote("\"endpoint\":\"" + configName + "\"");
        boolean firstMatch = true;
        ArrayNode all = routingsArray(routings);
        for (int i = 0; i < all.size(); i++) {
            JsonNode r = all.get(i);
            if (!exchange.equals(r.path("exchangeName").asText())) {
                continue;
            }
            boolean matches;
            try {
                matches = Pattern.compile(r.path("regex").asText("")).matcher(header).matches();
            } catch (PatternSyntaxException ex) {
                matches = false;
            }
            if (!matches) {
                continue;
            }
            //ours: an entry naming this subscriber, not a catch-all
            boolean ours = r.path("regex").asText("").contains("\"endpoint\":\"" + configName + "\"") || r.path("regex").asText("").contains(quoted);
            if (ours) {
                return Optional.of(new Route(exchange, r.path("routeKey").asText(), i, firstMatch));
            }
            firstMatch = false;
        }
        return Optional.empty();
    }

    /**
     * The routings with an entry for this subscriber before the exchange's first entry, so its batches go to its own
     * queue and everything else as before. Unchanged if it already has one.
     */
    public static String withRoute(String routings, String configName, String routeKey) {
        if (!ROUTE_KEY.matcher(routeKey).matches()) {
            throw new IllegalArgumentException("The route key must start with a letter and have only letters and digits (at most 30)");
        }
        String exchange = subscriberExchange(routings);
        ArrayNode all = routingsArray(routings);
        for (JsonNode r : all) {
            if (exchange.equals(r.path("exchangeName").asText()) && routeKey.equals(r.path("routeKey").asText())
                    && !r.path("regex").asText("").contains("\"endpoint\":\"" + configName + "\"")) {
                throw new IllegalArgumentException("The route key " + routeKey + " is already used for something else on " + exchange + ": pick another");
            }
        }
        Optional<Route> existing = route(routings, configName);
        if (existing.isPresent() && existing.get().first()) {
            return write(all);
        }
        if (existing.isPresent()) {
            all.remove(existing.get().index());
        }
        ObjectNode entry = JSON.createObjectNode();
        entry.put("exchangeName", exchange);
        entry.put("regex", ".*\"endpoint\":\"" + configName + "\".*");
        entry.put("routeKey", routeKey);
        entry.put("name", routeKey);
        entry.put("description", configName + " (vhp-subscriber) on its own queue");
        int at = all.size();
        for (int i = 0; i < all.size(); i++) {
            if (exchange.equals(all.get(i).path("exchangeName").asText())) {
                at = i;
                break;
            }
        }
        all.insert(at, entry);
        return write(all);
    }

    // ---------------------------------------------------------------- queue reader

    private static final String QUEUE_TAG = "<Queue>\\s*%s-[^<\\s]+\\s*</Queue>";

    /** The queue reader row that reads {@code queue}, if there's one: config_id to text of the queuereader rows. */
    public static Optional<String> readerFor(Map<String, String> readerRows, String queue) {
        Pattern tag = Pattern.compile("<Queue>\\s*" + Pattern.quote(queue) + "\\s*</Queue>");
        return new TreeMap<>(readerRows).entrySet().stream().filter(e -> tag.matcher(e.getValue()).find()).map(Map.Entry::getKey).findFirst();
    }

    /** The reader's config id for a route key, as on vhp-demo: Subscriber-&lt;key&gt;. */
    public static String readerName(String routeKey) {
        return "Subscriber-" + routeKey;
    }

    /** A queue reader row for the subscriber's queue: a copy of a subscriber reader of this system. */
    public static String readerRow(Map<String, String> readerRows, String exchange, String routeKey) {
        Pattern tag = Pattern.compile(String.format(QUEUE_TAG, Pattern.quote(exchange)));
        for (Map.Entry<String, String> e : new TreeMap<>(readerRows).entrySet()) {
            String xml = e.getValue();
            if (!xml.contains("<PostToSubscriberWebService")) {
                continue;
            }
            long tags = tag.matcher(xml).results().count();
            if (tags == 1) {
                //exactly one queue: a reader of several would be copied wrongly
                return tag.matcher(xml).replaceFirst(Matcher.quoteReplacement("<Queue>" + exchange + "-" + routeKey + "</Queue>"));
            }
        }
        throw new IllegalArgumentException("There is no subscriber queue reader (a queuereader row with <PostToSubscriberWebService/> and <Queue>"
                + exchange + "-...</Queue>) to copy. Add one in Queue Readers instead, reading " + exchange + "-" + routeKey);
    }

    // ---------------------------------------------------------------- the transform database

    /**
     * The SQL to make the subscriber's transform database, for a DBA: the DDS UI has no rights to create databases.
     *
     * @param ddl      the subscriber_transform tables (vhp-dbversions MySQL/subscriber_transform.sql, without its first two lines)
     * @param username the user the transform row connects as
     */
    public static String transformSql(String configName, String ddl, String username) {
        String db = transformDatabase(configName);
        return "-- The transform database for subscriber " + configName + ": the subscriber's id maps (pseudonymised or not).\n"
                + "-- Run it as a MySQL user that can create databases, on the server the row db_subscriber_transform:" + configName + " names.\n"
                + "CREATE DATABASE IF NOT EXISTS `" + db + "` CHARACTER SET latin1 COLLATE latin1_swedish_ci;\n"
                + "USE `" + db + "`;\n\n"
                + ddl.strip() + "\n\n"
                + "-- The transform connects as " + (username == null ? "the row's username" : "'" + username + "'") + ". If that user doesn't already"
                + " have rights on it (e.g. through a grant on `subscriber\\_transform\\_%`), give them, with the host it connects from:\n"
                + "-- GRANT SELECT, INSERT, UPDATE, DELETE ON `" + db + "`.* TO '" + (username == null ? "<user>" : username) + "'@'<host>';\n";
    }

    // ---------------------------------------------------------------- helpers

    private static ArrayNode routingsArray(String routings) {
        if (routings == null || routings.isBlank()) {
            return JSON.createArrayNode();
        }
        JsonNode node = read(routings, "the routings row");
        if (!node.isArray()) {
            throw new IllegalArgumentException("The routings row isn't a JSON array");
        }
        return (ArrayNode) node.deepCopy();
    }

    private static JsonNode read(String json, String what) {
        try {
            return JSON.readTree(json);
        } catch (Exception ex) {
            throw new IllegalArgumentException(what + " isn't valid JSON");
        }
    }

    static String write(JsonNode node) {
        try {
            return JSON.writeValueAsString(node);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
