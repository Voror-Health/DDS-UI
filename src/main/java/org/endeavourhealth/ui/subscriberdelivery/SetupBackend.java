package org.endeavourhealth.ui.subscriberdelivery;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Everything the set-up page reads and changes outside vhp-subscriber, behind one interface so that tests can use
 * fakes. {@link LiveSetupBackend} is the real one.
 */
public interface SetupBackend {

    /** Every row of an app_id, read from the config DB now (not ConfigManager's cache). */
    Map<String, String> configRows(String appId) throws Exception;

    void putConfigRow(String appId, String configId, String data) throws Exception;

    /** remote_subscriber_id values DataGenerator already uses (data_generator.subscriber_file_sender); empty if there's no DataGenerator */
    Set<Integer> dataGeneratorIds() throws Exception;

    /** @return null if the database answers and has the transform's tables, else what's wrong */
    String transformDbProblem(String transformRow) throws Exception;

    /** @return null if the queue is declared and bound, else what's missing */
    String queueProblem(String exchange, String queue, String routeKey) throws Exception;

    void declareAndBindQueue(String exchange, String queue, String routeKey) throws Exception;

    /** Queue reader config id to its last heartbeat (epoch ms). */
    Map<String, Long> readerHeartbeats() throws Exception;

    /** A DataSteward GET (service token), null on 404. */
    String dataSteward(String pathAndQuery) throws Exception;

    /** The link to a project in DataSteward's own UI, or null if it isn't known. */
    String dataStewardProjectLink(String projectUuid);

    record Service(UUID id, String name, String odsCode) {
    }

    List<Service> services() throws Exception;

    /** True if the publisher still has inbound messages queued: a full load then could miss data. */
    boolean inboundQueued(UUID serviceId) throws Exception;

    /** Queues the publisher's whole record for this subscriber (the queue reader's SubscriberFullLoad). */
    void queueFullLoad(UUID serviceId, String configName, String reason) throws Exception;

    /** The subscriber_transform tables, for the SQL the page hands to a DBA. */
    String transformDdl() throws Exception;

    /** Queue server numbers that can start readers over SSH (Queue Server Admin); empty where readers are started on the host. */
    List<String> queueServers() throws Exception;

    /** Starts a queue reader on a queue server (Queue Server Admin's SSH start). @return what the server said */
    String startReader(String serverNumber, String readerConfigId) throws Exception;
}
