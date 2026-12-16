package org.endeavourhealth.ui.subscriberdelivery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The DDS UI's subscriber set-up (vhp-subscriber PLAN.md step 4b): the checklist of everything a subscriber delivered by
 * vhp-subscriber needs, and the actions that put each item right.
 *
 * <p>vhp-subscriber's own parts (the subscriber, its settings, SFTP login, keys) are reached with <b>the signed-in
 * user's token</b>, so vhp-subscriber checks their role and records their name. The pipeline's parts (config rows,
 * routing, queue, queue reader, first load) are done here, admin only, and each is recorded in the subscriber's history
 * in vhp-subscriber too ({@code setupStep}), so one list shows every step with who did it and why.</p>
 */
public class SubscriberSetup {

    private static final Logger LOG = LoggerFactory.getLogger(SubscriberSetup.class);
    /** ConfigManager caches rows for 60 s and the routing manager the routings for 5 minutes. */
    static final Duration PIPELINE_PICKUP = Duration.ofMinutes(6);
    static final Duration READER_ALIVE = Duration.ofMinutes(2);
    /** Items that must all be ok before Go live. */
    static final List<String> REQUIRED = List.of("subscriber", "settings", "login", "keys", "configRows", "transformDb", "routing",
            "queue", "readerConfig", "readerRunning", "dataSteward");

    /** A request the page must change, with the HTTP status to answer. */
    public static class SetupException extends RuntimeException {
        private final int status;

        public SetupException(int status, String message) {
            super(message);
            this.status = status;
        }

        public int status() {
            return status;
        }
    }

    /**
     * @param status   ok, todo (not done yet), problem (done but wrong) or info
     * @param advice   what to do, when it isn't ok
     * @param required needed before Go live
     */
    public record Item(String key, String title, String status, String detail, String advice, boolean required) {
    }

    public record Publisher(String odsCode, String name, UUID serviceId, String serviceName, boolean inProject) {
    }

    /** Everything the Set-up tab shows. */
    public record Checklist(int id, String configName, String state, String ackLevel, boolean ready, boolean live, List<Item> items,
                            String exchange, String routeKey, String queue, String reader, String suggestedRouteKey, List<String> queueServers,
                            String readerCommand, String projectUuid, String projectLink, List<Publisher> publishers, Map<String, Object> subscriberRow,
                            String pipelineChangedAt, String firstLoadFrom, long dataReceived) {
    }

    private final SetupBackend backend;
    private final Upstream upstream;
    private final Clock clock;

    /** vhp-subscriber's admin API, with the user's token. */
    public interface Upstream {
        SubscriberDeliveryClient.Answer call(String method, String path, String authorization, String body) throws SubscriberDeliveryClient.NotAvailable;
    }

    public SubscriberSetup(SetupBackend backend, Upstream upstream, Clock clock) {
        this.backend = backend;
        this.upstream = upstream;
        this.clock = clock;
    }

    // ================================================================ the checklist

    public Checklist checklist(int id, String auth) throws Exception {
        JsonNode detail = upstreamJson("GET", "subscribers/" + id, auth, null);
        JsonNode sub = detail.path("subscriber");
        String name = sub.path("configName").asText();
        String state = sub.path("state").asText();
        List<Item> items = new ArrayList<>();
        long dataReceived = sub.path("unbundled").asLong();
        for (JsonNode n : sub.path("bundles")) {
            dataReceived += n.asLong();
        }

        // 1 the subscriber in vhp-subscriber
        Set<Integer> dgIds = backend.dataGeneratorIds();
        items.add(dgIds.contains(id)
                ? new Item("subscriber", "Subscriber in vhp-subscriber", "problem", "Id " + id + " is also a DataGenerator subscriber (subscriber_file_sender).",
                "Both would deliver under the same id. Add a new subscriber with another id and remove this one.", true)
                : new Item("subscriber", "Subscriber in vhp-subscriber", "ok", name + " (id " + id + "), " + state + ".", null, true));

        // 2 settings
        String settingsProblem = detail.path("settingsProblem").asText(null);
        JsonNode settings = null;
        if (!detail.path("settings").asText("").isBlank()) {
            settings = SetupRows.JSON.readTree(detail.path("settings").asText());
        }
        if (settings == null) {
            items.add(new Item("settings", "Delivery settings", "todo", "None yet.",
                    "Fill in the settings form: the receiver's PGP key, their SFTP server and the acknowledgement level. Test the connection before saving.", true));
        } else if (settingsProblem != null) {
            items.add(new Item("settings", "Delivery settings", "problem", settingsProblem, "Correct the settings and save them.", true));
        } else {
            items.add(new Item("settings", "Delivery settings", "ok", "Version " + sub.path("settingsVersion").asText() + ": "
                    + sub.path("ackLevel").asText() + ", " + sub.path("destination").asText() + ".", null, true));
        }

        // 3 SFTP login
        JsonNode cred = upstreamJson("GET", "subscribers/" + id + "/credential", auth, null);
        String kind = cred.path("kind").asText("none");
        items.add(switch (kind) {
            case "key" -> new Item("login", "SFTP login", "ok", "A key the VHP generated (config row " + cred.path("row").asText() + ").",
                    null, true);
            case "password" -> new Item("login", "SFTP login", "ok", "A password (config row " + cred.path("row").asText() + ").", null, true);
            default -> new Item("login", "SFTP login", "todo", "None yet (config row " + cred.path("row").asText() + ").",
                    "Generate a key and send the receiver its public key to authorise, or enter the password they gave you.", true);
        });

        // 4 keys
        SubscriberDeliveryClient.Answer signing = upstream.call("GET", "subscribers/signingKey", auth, null);
        boolean agentKey = settings == null || !"COMMITTED".equals(settings.path("ack_level").asText())
                || settings.path("ack").path("public_key").asText("").contains("BEGIN PGP PUBLIC KEY BLOCK");
        if (signing.status() != 200) {
            items.add(new Item("keys", "Keys", "problem", SubscriberDeliveryClient.errorOf(signing),
                    "vhp-subscriber needs its signing key (config row 'keys', app_id vhp-subscriber): see the vhp-subscriber README.", true));
        } else if (!agentKey) {
            items.add(new Item("keys", "Keys", "todo", "The VHP's signing key is there; the receiver agent's key isn't in the settings.",
                    "COMMITTED needs the agent's public key in the settings (ack.public_key).", true));
        } else {
            items.add(new Item("keys", "Keys", "ok", "The VHP signs with key " + SetupRows.JSON.readTree(signing.body()).path("fingerprint").asText()
                    + ". Give the receiver the public key (Receiver kit).", null, true));
        }

        // 5 config rows
        Map<String, String> subscriberRows = backend.configRows(SetupRows.SUBSCRIBER_APP_ID);
        Map<String, String> globalRows = backend.configRows("global");
        String subRow = subscriberRows.get(name);
        String transformRow = globalRows.get(SetupRows.TRANSFORM_PREFIX + name);
        Optional<String> rowProblem = SetupRows.subscriberRowProblem(subRow, id);
        if (subRow == null || transformRow == null) {
            items.add(new Item("configRows", "Pipeline config rows", "todo",
                    (subRow == null ? "No db_subscriber row '" + name + "'. " : "") + (transformRow == null ? "No row global/" + SetupRows.TRANSFORM_PREFIX + name + "." : ""),
                    "Fill in the subscriber form (cohort, pseudonymised...) and save it: both rows are written.", true));
        } else if (rowProblem.isPresent()) {
            items.add(new Item("configRows", "Pipeline config rows", "problem", rowProblem.get(), "Save the subscriber form again to put it right.", true));
        } else {
            items.add(new Item("configRows", "Pipeline config rows", "ok", "db_subscriber '" + name + "' (delivered by vhp-subscriber, id " + id
                    + ") and its transform row.", null, true));
        }

        // 6 transform database
        if (transformRow == null) {
            items.add(new Item("transformDb", "Transform database", "todo", "Needs the transform row first.", null, true));
        } else {
            String problem = backend.transformDbProblem(transformRow);
            items.add(problem == null
                    ? new Item("transformDb", "Transform database", "ok", SetupRows.transformDatabase(name) + " answers and has its tables.", null, true)
                    : new Item("transformDb", "Transform database", "todo", problem,
                    "Give the SQL (Transform database SQL) to someone who can create databases on that server, then check again.", true));
        }

        // 7 routing, 8 queue, 9 reader row, 10 reader running
        String routings = globalRows.get("routings");
        String exchange = SetupRows.subscriberExchange(routings);
        Optional<SetupRows.Route> route = SetupRows.route(routings, name);
        String routeKey = route.map(SetupRows.Route::routeKey).orElse(null);
        String queue = route.map(SetupRows.Route::queue).orElse(null);
        if (route.isEmpty()) {
            items.add(new Item("routing", "Routing to its own queue", "todo", "No routing entry for " + name + " on " + exchange + ".",
                    "Wire the pipeline: it adds the entry, the queue and its reader's config.", true));
        } else if (!route.get().first()) {
            items.add(new Item("routing", "Routing to its own queue", "problem", "There's an entry, but an earlier one on " + exchange
                    + " matches " + name + " first, so its batches don't reach " + queue + ".", "Wire the pipeline again: it moves the entry up.", true));
        } else {
            items.add(new Item("routing", "Routing to its own queue", "ok", "Batches for " + name + " go to " + queue + ".", null, true));
        }
        if (queue == null) {
            items.add(new Item("queue", "Queue", "todo", "Needs the routing entry first.", null, true));
        } else {
            String problem = backend.queueProblem(exchange, queue, routeKey);
            items.add(problem == null ? new Item("queue", "Queue", "ok", queue + " is declared and bound.", null, true)
                    : new Item("queue", "Queue", "todo", problem, "Wire the pipeline again.", true));
        }
        Map<String, String> readerRows = backend.configRows(SetupRows.READER_APP_ID);
        String reader = queue == null ? null : SetupRows.readerFor(readerRows, queue).orElse(null);
        if (queue == null) {
            items.add(new Item("readerConfig", "Queue reader config", "todo", "Needs the queue first.", null, true));
        } else if (reader == null) {
            items.add(new Item("readerConfig", "Queue reader config", "todo", "No queue reader reads " + queue + ".", "Wire the pipeline again.", true));
        } else {
            items.add(new Item("readerConfig", "Queue reader config", "ok", "Queue reader " + reader + " reads " + queue + ".", null, true));
        }
        List<String> servers = backend.queueServers();
        String readerCommand = null;
        if (reader == null) {
            items.add(new Item("readerRunning", "Queue reader running", "todo", "Needs its config first.", null, true));
        } else {
            Long beat = backend.readerHeartbeats().get(reader);
            boolean alive = beat != null && Duration.between(Instant.ofEpochMilli(beat), clock.instant()).compareTo(READER_ALIVE) < 0;
            readerCommand = "sudo systemctl enable --now vhp-queuereader@" + reader;
            items.add(alive ? new Item("readerRunning", "Queue reader running", "ok", reader + " is running.", null, true)
                    : new Item("readerRunning", "Queue reader running", "todo", beat == null ? reader + " has never run." : reader + " hasn't been heard from since "
                    + Instant.ofEpochMilli(beat) + ".", servers.isEmpty()
                    ? "Start it on the queue reader host: " + readerCommand
                    : "Start it on a queue server (below), or on the host where readers run.", true));
        }

        // 11 DataSteward
        String projectUuid = null;
        String projectLink = null;
        List<Publisher> publishers = new ArrayList<>();
        try {
            JsonNode project = null;
            String all = backend.dataSteward("/project");
            if (all != null) {
                for (JsonNode p : SetupRows.JSON.readTree(all)) {
                    if (name.equals(p.path("configName").asText())) {
                        project = p;
                        break;
                    }
                }
            }
            if (project == null) {
                items.add(new Item("dataSteward", "DataSteward project", "todo", "No project in DataSteward with config name " + name + ".",
                        "Create the project in DataSteward (config name " + name + ", its publishers, data sharing agreement and dates), then check again.", true));
            } else {
                projectUuid = project.path("uuid").asText();
                projectLink = backend.dataStewardProjectLink(projectUuid);
                Map<String, SetupBackend.Service> byOds = new LinkedHashMap<>();
                for (SetupBackend.Service s : backend.services()) {
                    if (s.odsCode() != null) {
                        byOds.putIfAbsent(s.odsCode().toUpperCase(Locale.ROOT), s);
                    }
                }
                String pubs = backend.dataSteward("/project/publishers?uuid=" + projectUuid);
                int valid = 0;
                List<String> notValid = new ArrayList<>();
                for (JsonNode org : pubs == null ? SetupRows.JSON.createArrayNode() : SetupRows.JSON.readTree(pubs)) {
                    String ods = org.path("odsCode").asText("");
                    boolean in = false;
                    if (!ods.isBlank()) {
                        String projects = backend.dataSteward("/organisation/distributionProjects?odsCode=" + java.net.URLEncoder.encode(ods, java.nio.charset.StandardCharsets.UTF_8));
                        if (projects != null) {
                            for (JsonNode p : SetupRows.JSON.readTree(projects)) {
                                in |= name.equals(p.path("configName").asText());
                            }
                        }
                    }
                    if (in) {
                        valid++;
                    } else {
                        notValid.add(ods.isBlank() ? org.path("name").asText() : ods);
                    }
                    SetupBackend.Service s = byOds.get(ods.toUpperCase(Locale.ROOT));
                    publishers.add(new Publisher(ods, org.path("name").asText(), s == null ? null : s.id(), s == null ? null : s.name(), in));
                }
                if (valid == 0) {
                    items.add(new Item("dataSteward", "DataSteward project", "problem", publishers.isEmpty()
                            ? "Project " + project.path("name").asText() + " has no publishers."
                            : "Project " + project.path("name").asText() + " isn't a valid distribution project for any of its publishers.",
                            "In DataSteward, check its publishers, its data sharing agreement and its start and end dates.", true));
                } else {
                    items.add(new Item("dataSteward", "DataSteward project", "ok", "Project " + project.path("name").asText() + ": "
                            + valid + " publisher" + (valid == 1 ? "" : "s") + (notValid.isEmpty() ? "." : "; not valid for " + String.join(", ", notValid) + "."),
                            null, true));
                }
            }
        } catch (Exception ex) {
            LOG.warn("Subscriber set-up: DataSteward check for {} failed", name, ex);
            items.add(new Item("dataSteward", "DataSteward project", "problem", "DataSteward couldn't be asked: " + ex.getMessage(), "Try again later.", true));
        }

        // 12 first load, 13 live
        Instant changed = pipelineChangedAt(id, auth);
        Instant firstLoadFrom = changed == null ? null : changed.plus(PIPELINE_PICKUP);
        items.add(dataReceived > 0
                ? new Item("firstLoad", "First load", "ok", dataReceived + " batches and bundles received so far.", null, false)
                : new Item("firstLoad", "First load", "todo", "No data received yet.",
                "Queue a first load for each publisher (below) once the pipeline is wired. Data received while it's paused waits for Go live.", false));
        boolean ready = items.stream().filter(Item::required).allMatch(i -> i.status().equals("ok"));
        boolean live = "running".equals(state);
        items.add(live ? new Item("live", "Live", "ok", "Running: bundles are sent.", null, false)
                : new Item("live", "Live", ready ? "todo" : "info", "It's " + state + ": nothing is sent.",
                ready ? "Every check passes: Go live when the receiver is ready." : "Go live once every check above passes.", false));

        Map<String, Object> rowFields = new LinkedHashMap<>();
        if (subRow != null) {
            try {
                JsonNode r = SetupRows.JSON.readTree(subRow);
                rowFields.put("cohortType", r.path("cohort_type").asText("all_patients"));
                rowFields.put("pseudonymised", r.path("pseudonymised").asBoolean(false));
                rowFields.put("excludeTestPatients", r.path("exclude_test_patients").asBoolean(false));
                rowFields.put("description", r.path("description").asText(""));
            } catch (Exception ignored) {
                //shown as a problem above
            }
        }
        return new Checklist(id, name, state, sub.path("ackLevel").asText(null), ready, live, items, exchange, routeKey, queue, reader,
                routeKey == null ? suggestRouteKey(name) : routeKey, servers, readerCommand, projectUuid, projectLink, publishers, rowFields,
                changed == null ? null : changed.toString(), firstLoadFrom == null ? null : firstLoadFrom.toString(), dataReceived);
    }

    /** A route key from the config name: new_icb -> NewIcb */
    static String suggestRouteKey(String configName) {
        StringBuilder b = new StringBuilder();
        for (String part : configName.split("_+")) {
            if (!part.isEmpty()) {
                b.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        String key = b.toString().replaceAll("[^A-Za-z0-9]", "");
        if (key.isEmpty() || !Character.isLetter(key.charAt(0))) {
            key = "S" + key;
        }
        return key.length() > 30 ? key.substring(0, 30) : key;
    }

    /** When the routing or the config rows last changed through this page: readers pick that up within {@link #PIPELINE_PICKUP}. */
    private Instant pipelineChangedAt(int id, String auth) throws Exception {
        JsonNode actions = upstreamJson("GET", "subscribers/" + id + "/actions?limit=200", auth, null);
        Instant latest = null;
        for (JsonNode a : actions) {
            String action = a.path("action").asText();
            if (action.equals("pipeline") || action.equals("config_rows")) {
                Instant at = Instant.parse(a.path("at").asText());
                if (latest == null || at.isAfter(latest)) {
                    latest = at;
                }
            }
        }
        return latest;
    }

    // ================================================================ actions

    /** The next id free in vhp-subscriber, DataGenerator and every db_subscriber row. */
    public int suggestId(String auth) throws Exception {
        int max = 100;
        for (JsonNode s : upstreamJson("GET", "subscribers", auth, null)) {
            max = Math.max(max, s.path("id").asInt());
        }
        for (int i : backend.dataGeneratorIds()) {
            max = Math.max(max, i);
        }
        for (String row : backend.configRows(SetupRows.SUBSCRIBER_APP_ID).values()) {
            try {
                max = Math.max(max, SetupRows.JSON.readTree(row).path("remote_subscriber_id").asInt(0));
            } catch (Exception ignored) {
                //not JSON: not ours to judge here
            }
        }
        return max + 1;
    }

    /** Adds the subscriber in vhp-subscriber, paused, after checking nothing else uses its id or name. */
    public SubscriberDeliveryClient.Answer create(int id, String configName, String reason, String auth) throws Exception {
        if (configName == null || !configName.matches("[a-z][a-z0-9_]{0,49}")) {
            throw new SetupException(400, "The config name must start with a letter and have only lower-case letters, digits and _ (at most 50)");
        }
        if (backend.dataGeneratorIds().contains(id)) {
            throw new SetupException(409, "Id " + id + " is a DataGenerator subscriber's (subscriber_file_sender): pick another");
        }
        Map<String, String> rows = backend.configRows(SetupRows.SUBSCRIBER_APP_ID);
        for (Map.Entry<String, String> e : rows.entrySet()) {
            JsonNode r = tryRead(e.getValue());
            if (r != null && r.path("remote_subscriber_id").asInt(-1) == id && !e.getKey().equals(configName)) {
                throw new SetupException(409, "Id " + id + " is already the remote_subscriber_id of db_subscriber row " + e.getKey() + ": pick another");
            }
        }
        String existing = rows.get(configName);
        if (existing != null) {
            JsonNode r = tryRead(existing);
            //an existing subscriber (internal Compass, a DataGenerator feed) must never be taken over by a new delivery
            if (r == null || !SetupRows.DELIVERY.equals(r.path("delivery").asText()) || r.path("remote_subscriber_id").asInt(-1) != id) {
                throw new SetupException(409, "There's already a subscriber called " + configName + " (db_subscriber row) delivered another way: pick another name");
            }
        }
        ObjectNode body = SetupRows.JSON.createObjectNode().put("id", id).put("configName", configName).put("reason", reason);
        return upstream.call("POST", "subscribers", auth, body.toString());
    }

    /** Writes the db_subscriber row and the transform row. */
    public String saveConfigRows(int id, SetupRows.SubscriberForm form, String reason, String auth) throws Exception {
        String name = configName(id, auth);
        requireReason(reason);
        Map<String, String> subscriberRows = backend.configRows(SetupRows.SUBSCRIBER_APP_ID);
        Map<String, String> global = backend.configRows("global");
        String row;
        String transform = global.get(SetupRows.TRANSFORM_PREFIX + name);
        try {
            row = SetupRows.subscriberRow(subscriberRows.get(name), id, form);
            if (transform == null) {
                Map<String, String> transforms = new LinkedHashMap<>();
                global.forEach((k, v) -> {
                    if (k.startsWith(SetupRows.TRANSFORM_PREFIX)) {
                        transforms.put(k, v);
                    }
                });
                transform = SetupRows.transformRow(transforms, name);
            }
        } catch (IllegalArgumentException ex) {
            throw new SetupException(400, ex.getMessage());
        }
        backend.putConfigRow(SetupRows.SUBSCRIBER_APP_ID, name, row);
        if (!global.containsKey(SetupRows.TRANSFORM_PREFIX + name)) {
            backend.putConfigRow("global", SetupRows.TRANSFORM_PREFIX + name, transform);
        }
        record(id, "config_rows", reason, Map.of("db_subscriber", name, "cohort_type", form.cohortType(), "pseudonymised", form.pseudonymised(),
                "transform_row", SetupRows.TRANSFORM_PREFIX + name), auth);
        return "Saved db_subscriber '" + name + "' and global/" + SetupRows.TRANSFORM_PREFIX + name + ". Readers use them within 6 minutes.";
    }

    /** The SQL for a DBA to make the transform database. */
    public String transformSql(int id, String auth) throws Exception {
        String name = configName(id, auth);
        String row = backend.configRows("global").get(SetupRows.TRANSFORM_PREFIX + name);
        String user = null;
        if (row != null) {
            JsonNode r = tryRead(row);
            user = r == null ? null : r.path("username").asText(null);
        }
        return SetupRows.transformSql(name, backend.transformDdl(), user);
    }

    /** The routing entry, the queue (declared and bound) and its reader's config row. Each step is safe to repeat. */
    public String wirePipeline(int id, String routeKey, String reason, String auth) throws Exception {
        String name = configName(id, auth);
        requireReason(reason);
        List<String> done = new ArrayList<>();
        Map<String, String> global = backend.configRows("global");
        String routings = global.get("routings");
        if (routings == null) {
            throw new SetupException(409, "There's no global 'routings' row: this system's pipeline isn't set up");
        }
        Optional<SetupRows.Route> existing = SetupRows.route(routings, name);
        String key = existing.map(SetupRows.Route::routeKey).orElse(routeKey);
        if (key == null || !SetupRows.ROUTE_KEY.matcher(key).matches()) {
            throw new SetupException(400, "The route key must start with a letter and have only letters and digits (at most 30)");
        }
        String updated;
        try {
            updated = SetupRows.withRoute(routings, name, key);
        } catch (IllegalArgumentException ex) {
            throw new SetupException(400, ex.getMessage());
        }
        if (!SetupRows.JSON.readTree(updated).equals(SetupRows.JSON.readTree(routings))) {
            backend.putConfigRow("global", "routings", updated);
            done.add("routing entry " + key + " added before the other " + SetupRows.subscriberExchange(routings) + " entries");
        }
        String exchange = SetupRows.subscriberExchange(updated);
        String queue = exchange + "-" + key;
        if (backend.queueProblem(exchange, queue, key) != null) {
            backend.declareAndBindQueue(exchange, queue, key);
            done.add("queue " + queue + " declared and bound");
        }
        Map<String, String> readers = backend.configRows(SetupRows.READER_APP_ID);
        if (SetupRows.readerFor(readers, queue).isEmpty()) {
            String readerId = SetupRows.readerName(key);
            if (readers.containsKey(readerId)) {
                throw new SetupException(409, "There's already a queue reader row " + readerId + " reading another queue: pick another route key");
            }
            try {
                backend.putConfigRow(SetupRows.READER_APP_ID, readerId, SetupRows.readerRow(readers, exchange, key));
            } catch (IllegalArgumentException ex) {
                throw new SetupException(409, ex.getMessage());
            }
            done.add("queue reader config " + readerId);
        }
        if (done.isEmpty()) {
            return "Nothing to do: the routing, queue and reader config were already there.";
        }
        record(id, "pipeline", reason, Map.of("route_key", key, "queue", queue, "done", done), auth);
        return "Done: " + String.join("; ", done) + ". Running readers use the new routing within 6 minutes.";
    }

    public String startReader(int id, String server, String reason, String auth) throws Exception {
        requireReason(reason);
        Checklist c = checklist(id, auth);
        if (c.reader() == null) {
            throw new SetupException(409, "Wire the pipeline first: there's no queue reader config for this subscriber");
        }
        if (server == null || !backend.queueServers().contains(server)) {
            throw new SetupException(400, "Pick one of the queue servers: " + backend.queueServers());
        }
        String message = backend.startReader(server, c.reader());
        record(id, "start_reader", reason, Map.of("reader", c.reader(), "server", "QR" + server), auth);
        return message + ". It shows as running once it has sent a heartbeat (within a minute).";
    }

    /** Queues a publisher's whole record for this subscriber. */
    public String firstLoad(int id, UUID serviceId, String reason, String auth) throws Exception {
        requireReason(reason);
        Checklist c = checklist(id, auth);
        for (String key : List.of("configRows", "transformDb", "routing", "queue", "readerConfig", "dataSteward")) {
            Item item = c.items().stream().filter(i -> i.key().equals(key)).findFirst().orElseThrow();
            if (!item.status().equals("ok")) {
                throw new SetupException(409, "Not yet: '" + item.title() + "' isn't done. The data would go nowhere or to the wrong place.");
            }
        }
        if (c.firstLoadFrom() != null && clock.instant().isBefore(Instant.parse(c.firstLoadFrom()))) {
            throw new SetupException(409, "Not yet: the pipeline changed at " + c.pipelineChangedAt() + " and running readers pick that up within"
                    + " 6 minutes. Try again after " + c.firstLoadFrom() + ".");
        }
        Publisher p = c.publishers().stream().filter(x -> serviceId.equals(x.serviceId())).findFirst()
                .orElseThrow(() -> new SetupException(400, "That service isn't one of the project's publishers"));
        if (!p.inProject()) {
            throw new SetupException(409, "The project isn't valid for " + p.odsCode() + " in DataSteward, so the protocol step would drop its data");
        }
        if (backend.inboundQueued(serviceId)) {
            throw new SetupException(409, "Not now: " + p.odsCode() + " still has inbound messages queued, and a full load could miss data. Try again when they're through.");
        }
        backend.queueFullLoad(serviceId, c.configName(), reason);
        record(id, "first_load", reason, Map.of("service_id", serviceId.toString(), "ods_code", p.odsCode()), auth);
        return "Queued " + p.odsCode() + " " + (p.serviceName() == null ? "" : p.serviceName()) + " for " + c.configName()
                + ". Its batches reach vhp-subscriber as the queues work through them; nothing is sent until Go live.";
    }

    /** Starts sending, once every required check passes. */
    public SubscriberDeliveryClient.Answer goLive(int id, String reason, String auth) throws Exception {
        requireReason(reason);
        Checklist c = checklist(id, auth);
        if (c.live()) {
            throw new SetupException(409, "It's already live");
        }
        List<String> missing = c.items().stream().filter(i -> i.required() && !i.status().equals("ok")).map(Item::title).toList();
        if (!missing.isEmpty()) {
            throw new SetupException(409, "Not every check passes yet: " + String.join(", ", missing));
        }
        String action = "failed".equals(c.state()) ? "retry" : "resume";
        return upstream.call("POST", "subscribers/" + id + "/" + action, auth,
                SetupRows.JSON.createObjectNode().put("reason", "Go live: " + reason.strip()).toString());
    }

    // ================================================================ helpers

    private String configName(int id, String auth) throws Exception {
        return upstreamJson("GET", "subscribers/" + id, auth, null).path("subscriber").path("configName").asText();
    }

    private void record(int id, String action, String reason, Map<String, Object> detail, String auth) {
        try {
            ObjectNode body = SetupRows.JSON.createObjectNode().put("action", action).put("reason", reason);
            body.set("detail", SetupRows.JSON.valueToTree(detail));
            SubscriberDeliveryClient.Answer a = upstream.call("POST", "subscribers/" + id + "/setupStep", auth, body.toString());
            if (a.status() != 200) {
                LOG.warn("Subscriber {}: set-up step {} done but not recorded in vhp-subscriber (HTTP {})", id, action, a.status());
            }
        } catch (Exception ex) {
            LOG.warn("Subscriber {}: set-up step {} done but not recorded in vhp-subscriber", id, action, ex);
        }
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.strip().length() < 5) {
            throw new SetupException(400, "Say why (at least 5 characters): it is kept with the action");
        }
    }

    private JsonNode upstreamJson(String method, String path, String auth, String body) throws Exception {
        SubscriberDeliveryClient.Answer a = upstream.call(method, path, auth, body);
        if (a.status() == 401) {
            throw new SetupException(502, "vhp-subscriber didn't accept your sign-in (HTTP 401). This is a set-up problem: see the DDS UI README, 'Subscriber Delivery'");
        }
        if (a.status() != 200) {
            throw new SetupException(a.status() == 404 ? 404 : a.status() == 403 ? 403 : 502, SubscriberDeliveryClient.errorOf(a));
        }
        return SetupRows.JSON.readTree(a.body());
    }

    private static JsonNode tryRead(String json) {
        try {
            return SetupRows.JSON.readTree(json);
        } catch (Exception ex) {
            return null;
        }
    }
}
