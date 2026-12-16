package org.endeavourhealth.ui.subscriberdelivery;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The set-up checklist and actions, with a fake pipeline and a fake vhp-subscriber. */
class SubscriberSetupTest {

    private static final Instant NOW = Instant.parse("2026-12-15T12:00:00Z");
    private static final UUID SERVICE = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final String AUTH = "Bearer user-token";

    private final Fake backend = new Fake();
    private final List<String> calls = new ArrayList<>();
    private final Map<String, String> answers = new HashMap<>();
    private Instant now = NOW;
    private SubscriberSetup setup;

    /** vhp-subscriber's answers for subscriber 12, new_icb */
    private String detail = "{\"subscriber\":{\"id\":12,\"configName\":\"new_icb\",\"state\":\"paused\",\"unbundled\":0,\"bundles\":{}},\"settings\":null}";
    private String credential = "{\"row\":\"sftp-12\",\"kind\":\"none\"}";
    private String actions = "[]";

    @BeforeEach
    void wire() {
        setup = new SubscriberSetup(backend, (method, path, auth, body) -> {
            assertEquals(AUTH, auth, "the user's own token goes to vhp-subscriber");
            calls.add(method + " " + path + (body == null ? "" : " " + body));
            String answer = switch (method + " " + path.replaceAll("\\?.*", "")) {
                case "GET subscribers/12" -> detail;
                case "GET subscribers/12/credential" -> credential;
                case "GET subscribers/signingKey" -> "{\"publicKey\":\"-----BEGIN PGP PUBLIC KEY BLOCK-----\",\"fingerprint\":\"abcd\"}";
                case "GET subscribers/12/actions" -> actions;
                case "GET subscribers" -> "[{\"id\":12},{\"id\":101}]";
                default -> answers.getOrDefault(method + " " + path, "{\"message\":\"ok\"}");
            };
            return new SubscriberDeliveryClient.Answer(200, answer);
        }, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private SubscriberSetup.Item item(SubscriberSetup.Checklist c, String key) {
        return c.items().stream().filter(i -> i.key().equals(key)).findFirst().orElseThrow();
    }

    /** Everything done, as after a full set-up. */
    private void everythingDone() throws Exception {
        detail = "{\"subscriber\":{\"id\":12,\"configName\":\"new_icb\",\"state\":\"paused\",\"settingsVersion\":1,\"ackLevel\":\"DELIVERED\","
                + "\"destination\":\"sftp://vhp@h/in\",\"unbundled\":3,\"bundles\":{}},\"settings\":\"{\\\"ack_level\\\":\\\"DELIVERED\\\"}\"}";
        credential = "{\"row\":\"sftp-12\",\"kind\":\"key\",\"publicKey\":\"ssh-ed25519 AAAA\"}";
        setup.saveConfigRows(12, new SetupRows.SubscriberForm("all_patients", false, false, null), "new feed ok", AUTH);
        backend.transformOk = true;
        setup.wirePipeline(12, "NewIcb", "own queue please", AUTH);
        backend.heartbeats.put("Subscriber-NewIcb", NOW.toEpochMilli());
        backend.project = true;
    }

    @Test
    void aNewSubscriberHasEverythingToDo() throws Exception {
        SubscriberSetup.Checklist c = setup.checklist(12, AUTH);
        assertFalse(c.ready());
        assertEquals("todo", item(c, "settings").status());
        assertEquals("todo", item(c, "login").status());
        assertEquals("todo", item(c, "configRows").status());
        assertEquals("todo", item(c, "routing").status());
        assertEquals("todo", item(c, "dataSteward").status());
        assertEquals("NewIcb", c.suggestedRouteKey());
        assertTrue(item(c, "subscriber").status().equals("ok"));
    }

    @Test
    void whenEverythingIsDoneItIsReadyAndGoLiveResumes() throws Exception {
        everythingDone();
        SubscriberSetup.Checklist c = setup.checklist(12, AUTH);
        for (SubscriberSetup.Item i : c.items()) {
            if (i.required()) {
                assertEquals("ok", i.status(), i.key() + ": " + i.detail() + " / " + i.advice());
            }
        }
        assertTrue(c.ready());
        assertEquals("VhpSubscriber-NewIcb", c.queue());
        assertEquals("Subscriber-NewIcb", c.reader());
        assertEquals(SERVICE, c.publishers().get(0).serviceId());
        calls.clear();
        setup.goLive(12, "receiver is ready", AUTH);
        assertTrue(calls.contains("POST subscribers/12/resume {\"reason\":\"Go live: receiver is ready\"}"), calls.toString());
    }

    @Test
    void goLiveIsRefusedUntilEveryCheckPasses() {
        SubscriberSetup.SetupException ex = assertThrows(SubscriberSetup.SetupException.class, () -> setup.goLive(12, "receiver is ready", AUTH));
        assertEquals(409, ex.status());
        assertTrue(ex.getMessage().contains("Delivery settings"), ex.getMessage());
        assertTrue(calls.stream().noneMatch(c -> c.contains("/resume")));
    }

    @Test
    void wiringThePipelineAddsRoutingQueueAndReaderAndRecordsIt() throws Exception {
        String message = setup.wirePipeline(12, "NewIcb", "own queue please", AUTH);
        assertTrue(message.contains("routing entry NewIcb") && message.contains("queue VhpSubscriber-NewIcb") && message.contains("Subscriber-NewIcb"), message);
        assertTrue(backend.global.get("routings").contains("\"endpoint\\\":\\\"new_icb\\\""), backend.global.get("routings"));
        assertTrue(backend.queues.contains("VhpSubscriber-NewIcb/NewIcb"));
        assertTrue(backend.readers.get("Subscriber-NewIcb").contains("<Queue>VhpSubscriber-NewIcb</Queue>"));
        assertTrue(calls.stream().anyMatch(c -> c.startsWith("POST subscribers/12/setupStep") && c.contains("\"action\":\"pipeline\"")), calls.toString());
        assertTrue(setup.wirePipeline(12, "Other", "again, why not", AUTH).startsWith("Nothing to do"), "safe to repeat; the key in use is kept");
    }

    @Test
    void anExistingSubscriberIsNeverTakenOver() {
        backend.subscribers.put("demo_compass", "{\"subscriber_type\":\"compass_v2\",\"cohort_type\":\"all_patients\"}");
        assertEquals(409, assertThrows(SubscriberSetup.SetupException.class, () -> setup.create(13, "demo_compass", "take it over", AUTH)).status());
        backend.dataGenerator.add(14);
        assertEquals(409, assertThrows(SubscriberSetup.SetupException.class, () -> setup.create(14, "fresh_one", "a DG id", AUTH)).status());
        backend.subscribers.put("other", "{\"remote_subscriber_id\":15,\"delivery\":\"vhp-subscriber\"}");
        assertEquals(409, assertThrows(SubscriberSetup.SetupException.class, () -> setup.create(15, "fresh_one", "id in use", AUTH)).status());
        assertTrue(calls.stream().noneMatch(c -> c.startsWith("POST subscribers ")), "nothing reached vhp-subscriber");
    }

    @Test
    void theSuggestedIdIsFreeEverywhere() throws Exception {
        backend.dataGenerator.add(150);
        backend.subscribers.put("x", "{\"remote_subscriber_id\":160}");
        assertEquals(161, setup.suggestId(AUTH));
    }

    @Test
    void aFirstLoadWaitsUntilReadersHaveTheNewRouting() throws Exception {
        everythingDone();
        actions = "[{\"at\":\"2026-12-15T11:58:00Z\",\"action\":\"pipeline\"}]";
        SubscriberSetup.SetupException ex = assertThrows(SubscriberSetup.SetupException.class, () -> setup.firstLoad(12, SERVICE, "first load now", AUTH));
        assertTrue(ex.getMessage().contains("2026-12-15T12:04:00Z"), ex.getMessage());
        assertTrue(backend.loads.isEmpty());

        actions = "[{\"at\":\"2026-12-15T11:50:00Z\",\"action\":\"pipeline\"}]";
        backend.inbound = true;
        assertTrue(assertThrows(SubscriberSetup.SetupException.class, () -> setup.firstLoad(12, SERVICE, "first load now", AUTH))
                .getMessage().contains("inbound messages queued"));
        backend.inbound = false;
        setup.firstLoad(12, SERVICE, "first load now", AUTH);
        assertEquals(List.of(SERVICE + " new_icb"), backend.loads);
        assertTrue(calls.stream().anyMatch(c -> c.contains("\"action\":\"first_load\"")));
    }

    @Test
    void aFirstLoadIsRefusedBeforeThePipelineIsWired() {
        assertThrows(SubscriberSetup.SetupException.class, () -> setup.firstLoad(12, SERVICE, "first load now", AUTH));
        assertTrue(backend.loads.isEmpty());
    }

    @Test
    void aRouteKeyClashingWithAnotherReaderIsRefused() {
        backend.readers.put("Subscriber-NewIcb", "<Queue>VhpSubscriber-Something</Queue><PostToSubscriberWebService/>");
        assertEquals(409, assertThrows(SubscriberSetup.SetupException.class, () -> setup.wirePipeline(12, "NewIcb", "own queue please", AUTH)).status());
    }

    @Test
    void reasonsAreNeeded() {
        assertEquals(400, assertThrows(SubscriberSetup.SetupException.class, () -> setup.wirePipeline(12, "NewIcb", "no", AUTH)).status());
        assertEquals(400, assertThrows(SubscriberSetup.SetupException.class,
                () -> setup.saveConfigRows(12, new SetupRows.SubscriberForm("all_patients", false, false, null), "", AUTH)).status());
    }

    /** A pipeline in memory. */
    static final class Fake implements SetupBackend {
        final Map<String, String> subscribers = new HashMap<>();
        final Map<String, String> global = new HashMap<>(Map.of("routings", SetupRowsTest.ROUTINGS,
                "db_subscriber_transform:demo_compass", "{\"url\":\"jdbc:mysql://h/subscriber_transform_demo_compass\",\"username\":\"u\",\"password\":\"p\"}"));
        final Map<String, String> readers = new HashMap<>(Map.of("Subscriber-A",
                "<QueueReaderConfiguration><Queue>VhpSubscriber-A</Queue><Pipeline><PostToSubscriberWebService/></Pipeline></QueueReaderConfiguration>"));
        final Set<String> queues = new HashSet<>();
        final Set<Integer> dataGenerator = new HashSet<>();
        final Map<String, Long> heartbeats = new HashMap<>();
        final List<String> loads = new ArrayList<>();
        boolean transformOk;
        boolean project;
        boolean inbound;

        private Map<String, String> rows(String appId) {
            return switch (appId) {
                case "db_subscriber" -> subscribers;
                case "global" -> global;
                case "queuereader" -> readers;
                default -> throw new IllegalArgumentException(appId);
            };
        }

        @Override
        public Map<String, String> configRows(String appId) {
            return new HashMap<>(rows(appId));
        }

        @Override
        public void putConfigRow(String appId, String configId, String data) {
            rows(appId).put(configId, data);
        }

        @Override
        public Set<Integer> dataGeneratorIds() {
            return dataGenerator;
        }

        @Override
        public String transformDbProblem(String transformRow) {
            assertTrue(transformRow.contains("subscriber_transform_new_icb"), transformRow);
            return transformOk ? null : "Unknown database 'subscriber_transform_new_icb'";
        }

        @Override
        public String queueProblem(String exchange, String queue, String routeKey) {
            return queues.contains(queue + "/" + routeKey) ? null : "not declared";
        }

        @Override
        public void declareAndBindQueue(String exchange, String queue, String routeKey) {
            queues.add(queue + "/" + routeKey);
        }

        @Override
        public Map<String, Long> readerHeartbeats() {
            return heartbeats;
        }

        @Override
        public String dataSteward(String pathAndQuery) {
            if (!project) {
                return "[]";
            }
            if (pathAndQuery.equals("/project")) {
                return "[{\"uuid\":\"p-1\",\"name\":\"New ICB\",\"configName\":\"new_icb\"}]";
            }
            if (pathAndQuery.startsWith("/project/publishers")) {
                return "[{\"odsCode\":\"F12345\",\"name\":\"Practice\"}]";
            }
            if (pathAndQuery.startsWith("/organisation/distributionProjects?odsCode=F12345")) {
                return "[{\"uuid\":\"p-1\",\"configName\":\"new_icb\"}]";
            }
            return null;
        }

        @Override
        public String dataStewardProjectLink(String projectUuid) {
            return "https://ds/project/" + projectUuid;
        }

        @Override
        public List<Service> services() {
            return List.of(new Service(SERVICE, "Practice", "F12345"));
        }

        @Override
        public boolean inboundQueued(UUID serviceId) {
            return inbound;
        }

        @Override
        public void queueFullLoad(UUID serviceId, String configName, String reason) {
            loads.add(serviceId + " " + configName);
        }

        @Override
        public String transformDdl() {
            return "CREATE TABLE subscriber_id_map (id int);";
        }

        @Override
        public List<String> queueServers() {
            return List.of();
        }

        @Override
        public String startReader(String serverNumber, String readerConfigId) {
            throw new UnsupportedOperationException();
        }
    }
}
