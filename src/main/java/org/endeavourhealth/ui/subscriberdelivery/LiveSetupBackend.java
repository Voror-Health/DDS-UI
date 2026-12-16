package org.endeavourhealth.ui.subscriberdelivery;

import com.fasterxml.jackson.databind.JsonNode;
import org.endeavourhealth.common.config.ConfigManager;
import org.endeavourhealth.core.database.dal.DalProvider;

import org.endeavourhealth.core.database.dal.audit.models.ApplicationHeartbeat;
import org.endeavourhealth.core.database.rdbms.ConnectionManager;
import org.endeavourhealth.core.fhirStorage.ServiceInterfaceEndpoint;
import org.endeavourhealth.core.messaging.pipeline.components.OpenEnvelope;
import org.endeavourhealth.core.queueing.QueueHelper;
import org.endeavourhealth.ui.datasteward.DataStewardClient;
import org.endeavourhealth.ui.datasteward.DataStewardConfig;
import org.endeavourhealth.ui.endpoints.QueueServerEndpoint;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The real {@link SetupBackend}: the config DB, DataGenerator's database, RabbitMQ, DataSteward and the queue servers. */
public class LiveSetupBackend implements SetupBackend {

    @Override
    public Map<String, String> configRows(String appId) {
        //ConfigManager.getConfigurations reads the DB every time; getConfiguration caches, which would hide a change
        return new HashMap<>(ConfigManager.getConfigurations(appId));
    }

    @Override
    public void putConfigRow(String appId, String configId, String data) throws Exception {
        ConfigManager.setConfiguration(configId, appId, data); //configId first, as ConfigManagerEndpoint calls it
    }

    @Override
    public Set<Integer> dataGeneratorIds() throws Exception {
        if (ConfigManager.getConfigurations("global").get("db_data_generator") == null
                && ConfigManager.getConfigurations(ConfigManager.getAppId()).get("db_data_generator") == null) {
            return Set.of(); //no DataGenerator on this system
        }
        Set<Integer> ids = new HashSet<>();
        try (Connection c = ConnectionManager.getDataGeneratorConnection();
             PreparedStatement ps = c.prepareStatement("SELECT subscriber_id FROM subscriber_file_sender");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ids.add(rs.getInt(1));
            }
        }
        return ids;
    }

    @Override
    public String transformDbProblem(String transformRow) {
        JsonNode row;
        try {
            row = SetupRows.JSON.readTree(transformRow);
        } catch (Exception ex) {
            return "The row isn't valid JSON.";
        }
        String url = row.path("url").asText("");
        if (!url.startsWith("jdbc:mysql:")) {
            return "The row's url isn't a MySQL JDBC URL.";
        }
        try (Connection c = DriverManager.getConnection(url, row.path("username").asText(), row.path("password").asText());
             PreparedStatement ps = c.prepareStatement("SELECT 1 FROM subscriber_id_map LIMIT 1")) {
            ps.executeQuery().close();
            return null;
        } catch (SQLException ex) {
            //the message names the database or the table, never the password
            return "Can't use it: " + ex.getMessage();
        }
    }

    @Override
    public String queueProblem(String exchange, String queue, String routeKey) throws Exception {
        return RabbitQueues.get().problem(exchange, queue, routeKey);
    }

    @Override
    public void declareAndBindQueue(String exchange, String queue, String routeKey) throws Exception {
        RabbitQueues.get().declareAndBind(exchange, queue, routeKey);
    }

    @Override
    public Map<String, Long> readerHeartbeats() throws Exception {
        Map<String, Long> out = new HashMap<>();
        for (ApplicationHeartbeat h : DalProvider.factoryApplicationHeartbeatDal().getLatest()) {
            if ("queuereader".equals(h.getApplicationName()) && h.getApplicationInstanceName() != null && h.getTimestmp() != null) {
                out.merge(h.getApplicationInstanceName(), h.getTimestmp().getTime(), Math::max);
            }
        }
        return out;
    }

    @Override
    public String dataSteward(String pathAndQuery) throws Exception {
        return DataStewardClient.getInstance().getJson(pathAndQuery);
    }

    @Override
    public String dataStewardProjectLink(String projectUuid) {
        try {
            String url = DataStewardConfig.fromConfigManager().url().replaceAll("/+$", "").replaceAll("/machine-api$", "");
            return url + "/project/" + projectUuid;
        } catch (Exception ex) {
            return null;
        }
    }

    @Override
    public List<SetupBackend.Service> services() throws Exception {
        List<SetupBackend.Service> out = new ArrayList<>();
        for (org.endeavourhealth.core.database.dal.admin.models.Service s : DalProvider.factoryServiceDal().getAll()) {
            out.add(new SetupBackend.Service(s.getId(), s.getName(), s.getLocalId()));
        }
        return out;
    }

    @Override
    public boolean inboundQueued(UUID serviceId) throws Exception {
        org.endeavourhealth.core.database.dal.admin.models.Service service = DalProvider.factoryServiceDal().getById(serviceId);
        if (service == null) {
            throw new IllegalArgumentException("No service " + serviceId);
        }
        for (ServiceInterfaceEndpoint e : service.getEndpointsList()) {
            if (e.getSystemUuid() != null && OpenEnvelope.isAnythingInInboundQueue(serviceId, e.getSystemUuid())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void queueFullLoad(UUID serviceId, String configName, String reason) throws Exception {
        //as the queue reader's "SubscriberFullLoad <service> <reason> true <subscriber>" and Exchange Audit's "Full refresh"
        QueueHelper.queueUpFullServiceForPopulatingSubscriber(serviceId, false, true, true, Set.of(configName), reason);
    }

    @Override
    public String transformDdl() throws Exception {
        try (InputStream in = LiveSetupBackend.class.getResourceAsStream("subscriber_transform.sql")) {
            if (in == null) {
                throw new IllegalStateException("subscriber_transform.sql is missing from the DDS UI build");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Override
    public List<String> queueServers() throws Exception {
        return QueueServerEndpoint.serverNumbers();
    }

    @Override
    public String startReader(String serverNumber, String readerConfigId) throws Exception {
        return QueueServerEndpoint.startReader(serverNumber, readerConfigId);
    }
}
