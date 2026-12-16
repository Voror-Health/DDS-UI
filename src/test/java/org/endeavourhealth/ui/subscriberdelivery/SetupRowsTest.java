package org.endeavourhealth.ui.subscriberdelivery;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The config rows the set-up page writes, without a config DB. */
class SetupRowsTest {

    /** As on vhp-demo: protocol, then the subscriber exchange's catch-all. */
    static final String ROUTINGS = "[{\"exchangeName\":\"VhpProtocol\",\"regex\":\".*\",\"routeKey\":\"A\"},"
            + "{\"exchangeName\":\"VhpSubscriber\",\"regex\":\".*\",\"routeKey\":\"A\"}]";

    private static JsonNode json(String s) throws Exception {
        return SetupRows.JSON.readTree(s);
    }

    @Test
    void theSubscriberRowIsCompassV2DeliveredByVhpSubscriberAndKeepsOtherFields() throws Exception {
        JsonNode row = json(SetupRows.subscriberRow("{\"subscriber_type\":\"compass_v2\",\"excluded_nhs_number_regex\":\"999.*\"}", 12,
                new SetupRows.SubscriberForm("all_patients", false, true, "New ICB")));
        assertEquals(12, row.get("remote_subscriber_id").asInt());
        assertEquals("vhp-subscriber", row.get("delivery").asText());
        assertEquals("999.*", row.get("excluded_nhs_number_regex").asText(), "fields the form doesn't cover are kept");
        assertTrue(row.get("exclude_test_patients").asBoolean());
        assertTrue(SetupRows.subscriberRowProblem(SetupRows.write(row), 12).isEmpty());

        assertThrows(IllegalArgumentException.class, () -> SetupRows.subscriberRow("{\"subscriber_type\":\"enterprise_pseudo\"}", 12,
                new SetupRows.SubscriberForm("all_patients", false, false, null)), "only Compass v2");
        assertThrows(IllegalArgumentException.class, () -> SetupRows.subscriberRow("{\"remote_subscriber_id\":5}", 12,
                new SetupRows.SubscriberForm("all_patients", false, false, null)), "another delivery's row");
        assertThrows(IllegalArgumentException.class, () -> SetupRows.subscriberRow(null, 12,
                new SetupRows.SubscriberForm("x'; DROP", false, false, null)));
        assertTrue(SetupRows.subscriberRowProblem("{\"subscriber_type\":\"compass_v2\",\"remote_subscriber_id\":12}", 12).get()
                .contains("DataGenerator"), "without delivery the queue reader sends to DataGenerator");
    }

    @Test
    void theTransformRowIsAnotherSubscribersWithItsOwnDatabase() {
        String row = SetupRows.transformRow(Map.of("db_subscriber_transform:demo_compass",
                "{\"url\":\"jdbc:mysql://h:3306/subscriber_transform_demo_compass?useSSL=false\",\"username\":\"u\",\"password\":\"p\"}"), "new_icb");
        assertTrue(row.contains("/subscriber_transform_new_icb?useSSL=false"), row);
        assertThrows(IllegalArgumentException.class, () -> SetupRows.transformRow(Map.of(), "new_icb"));
    }

    @Test
    void theRoutingEntryGoesBeforeTheCatchAll() throws Exception {
        assertTrue(SetupRows.route(ROUTINGS, "new_icb").isEmpty(), "the catch-all isn't 'its' entry");
        String updated = SetupRows.withRoute(ROUTINGS, "new_icb", "NewIcb");
        JsonNode all = json(updated);
        assertEquals(3, all.size());
        assertEquals("VhpProtocol", all.get(0).get("exchangeName").asText(), "other exchanges untouched");
        assertEquals("NewIcb", all.get(1).get("routeKey").asText(), "before the subscriber catch-all");
        SetupRows.Route route = SetupRows.route(updated, "new_icb").orElseThrow();
        assertTrue(route.first());
        assertEquals("VhpSubscriber-NewIcb", route.queue());
        assertEquals(updated, SetupRows.withRoute(updated, "new_icb", "NewIcb"), "safe to repeat");
        assertTrue(SetupRows.route(updated, "new_icb_two").isEmpty(), "another subscriber whose name starts the same isn't matched");
    }

    @Test
    void anEntryBehindACatchAllIsMovedUp() throws Exception {
        String behind = "[{\"exchangeName\":\"VhpSubscriber\",\"regex\":\".*\",\"routeKey\":\"A\"},"
                + "{\"exchangeName\":\"VhpSubscriber\",\"regex\":\".*\\\"endpoint\\\":\\\"new_icb\\\".*\",\"routeKey\":\"NewIcb\"}]";
        assertFalse(SetupRows.route(behind, "new_icb").orElseThrow().first());
        JsonNode fixed = json(SetupRows.withRoute(behind, "new_icb", "NewIcb"));
        assertEquals(2, fixed.size());
        assertEquals("NewIcb", fixed.get(0).get("routeKey").asText());
    }

    @Test
    void aRouteKeyInUseOrUnsafeIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> SetupRows.withRoute(ROUTINGS, "new_icb", "A"), "the catch-all's key");
        assertThrows(IllegalArgumentException.class, () -> SetupRows.withRoute(ROUTINGS, "new_icb", "a b"));
        assertThrows(IllegalArgumentException.class, () -> SetupRows.withRoute(ROUTINGS, "new_icb", "1x"));
    }

    @Test
    void theReaderIsACopyOfASubscriberReaderForItsQueue() {
        Map<String, String> readers = Map.of(
                "Protocol-A", "<QueueReaderConfiguration><Queue>VhpProtocol-A</Queue><Pipeline><RunDataDistributionProtocols/></Pipeline></QueueReaderConfiguration>",
                "Subscriber-A", "<QueueReaderConfiguration><Queue>VhpSubscriber-A</Queue><Pipeline><PostToSubscriberWebService/></Pipeline></QueueReaderConfiguration>");
        String row = SetupRows.readerRow(readers, "VhpSubscriber", "NewIcb");
        assertTrue(row.contains("<Queue>VhpSubscriber-NewIcb</Queue>") && row.contains("<PostToSubscriberWebService/>"), row);
        assertEquals("Subscriber-A", SetupRows.readerFor(readers, "VhpSubscriber-A").orElseThrow());
        assertTrue(SetupRows.readerFor(readers, "VhpSubscriber-NewIcb").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> SetupRows.readerRow(Map.of("Protocol-A", readers.get("Protocol-A")), "VhpSubscriber", "X"));
    }

    @Test
    void theTransformSqlMakesTheSubscribersOwnDatabase() {
        String sql = SetupRows.transformSql("new_icb", "CREATE TABLE subscriber_id_map (id int);", "endeavour");
        assertTrue(sql.contains("CREATE DATABASE IF NOT EXISTS `subscriber_transform_new_icb`"));
        assertTrue(sql.contains("USE `subscriber_transform_new_icb`;\n\nCREATE TABLE subscriber_id_map"));
        assertTrue(sql.contains("TO 'endeavour'@'<host>'"));
        assertTrue(new LiveSetupBackendDdl().ddl().contains("CREATE TABLE `subscriber_id_map`"), "the DDL is in the build");
    }

    /** The resource the live backend reads. */
    static final class LiveSetupBackendDdl {
        String ddl() {
            try {
                return new LiveSetupBackend().transformDdl();
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        }
    }
}
