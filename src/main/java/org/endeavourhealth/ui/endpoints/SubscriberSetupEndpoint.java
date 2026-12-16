package org.endeavourhealth.ui.endpoints;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.endeavourhealth.ui.security.Roles;
import org.endeavourhealth.ui.subscriberdelivery.LiveSetupBackend;
import org.endeavourhealth.ui.subscriberdelivery.SetupRows;
import org.endeavourhealth.ui.subscriberdelivery.SubscriberDeliveryClient;
import org.endeavourhealth.ui.subscriberdelivery.SubscriberSetup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Subscriber Delivery set-up (vhp-subscriber PLAN.md step 4b): one place to set up a subscriber delivered by
 * vhp-subscriber. Looking needs {@code vhp_ui_user}; every change needs {@code vhp_ui_admin} and a reason.
 */
@Path("/subscriberSetup")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({Roles.USER, Roles.ADMIN})
public class SubscriberSetupEndpoint {

    private static final Logger LOG = LoggerFactory.getLogger(SubscriberSetupEndpoint.class);

    private static volatile SubscriberSetup setup;

    /** Tests. */
    public static void initialise(SubscriberSetup s) {
        setup = s;
    }

    static SubscriberSetup setup() {
        SubscriberSetup s = setup;
        if (s == null) {
            s = new SubscriberSetup(new LiveSetupBackend(),
                    (method, path, auth, body) -> SubscriberDeliveryClient.get().call(method, path, auth, body), Clock.systemUTC());
            setup = s;
        }
        return s;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CreateRequest(Integer id, String configName, String reason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RowsRequest(String cohortType, Boolean pseudonymised, Boolean excludeTestPatients, String description, String reason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ActionRequest(String reason, String routeKey, String server, UUID serviceId) {
    }

    @GET
    @Path("/{id: \\d{1,9}}")
    public Response checklist(@PathParam("id") int id, @HeaderParam("Authorization") String auth) {
        return handle(() -> Response.ok(setup().checklist(id, auth)).build());
    }

    @GET
    @Path("/suggestId")
    public Response suggestId(@HeaderParam("Authorization") String auth) {
        return handle(() -> Response.ok(Map.of("id", setup().suggestId(auth))).build());
    }

    @GET
    @Path("/{id: \\d{1,9}}/transformSql")
    @Produces(MediaType.TEXT_PLAIN)
    public Response transformSql(@PathParam("id") int id, @HeaderParam("Authorization") String auth) {
        return handle(() -> Response.ok(setup().transformSql(id, auth), MediaType.TEXT_PLAIN_TYPE.withCharset("UTF-8")).build());
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ADMIN)
    public Response create(CreateRequest request, @HeaderParam("Authorization") String auth) {
        return handle(() -> {
            if (request == null || request.id() == null) {
                return error(400, "Send {\"id\": n, \"configName\": \"...\", \"reason\": \"...\"}");
            }
            SubscriberDeliveryClient.Answer a = setup().create(request.id(), request.configName(), request.reason(), auth);
            return Response.status(a.status()).type(MediaType.APPLICATION_JSON).entity(a.body()).build();
        });
    }

    @PUT
    @Path("/{id: \\d{1,9}}/configRows")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ADMIN)
    public Response configRows(@PathParam("id") int id, RowsRequest r, @HeaderParam("Authorization") String auth) {
        return handle(() -> {
            if (r == null) {
                return error(400, "Send the subscriber form");
            }
            SetupRows.SubscriberForm form = new SetupRows.SubscriberForm(r.cohortType() == null ? "all_patients" : r.cohortType(),
                    Boolean.TRUE.equals(r.pseudonymised()), Boolean.TRUE.equals(r.excludeTestPatients()), r.description());
            return done(setup().saveConfigRows(id, form, r.reason(), auth));
        });
    }

    @POST
    @Path("/{id: \\d{1,9}}/{action: pipeline|startReader|firstLoad|goLive}")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ADMIN)
    public Response act(@PathParam("id") int id, @PathParam("action") String action, ActionRequest r, @HeaderParam("Authorization") String auth) {
        return handle(() -> {
            ActionRequest req = r == null ? new ActionRequest(null, null, null, null) : r;
            return switch (action) {
                case "pipeline" -> done(setup().wirePipeline(id, req.routeKey(), req.reason(), auth));
                case "startReader" -> done(setup().startReader(id, req.server(), req.reason(), auth));
                case "firstLoad" -> {
                    if (req.serviceId() == null) {
                        yield error(400, "Send {\"serviceId\": \"...\", \"reason\": \"...\"}");
                    }
                    yield done(setup().firstLoad(id, req.serviceId(), req.reason(), auth));
                }
                default -> {
                    SubscriberDeliveryClient.Answer a = setup().goLive(id, req.reason(), auth);
                    yield a.status() == 200 ? done("Live: a worker starts sending within a few seconds.")
                            : Response.status(a.status()).type(MediaType.APPLICATION_JSON).entity(a.body()).build();
                }
            };
        });
    }

    private interface Call {
        Response call() throws Exception;
    }

    private static Response handle(Call call) {
        try {
            return call.call();
        } catch (SubscriberSetup.SetupException ex) {
            return error(ex.status(), ex.getMessage());
        } catch (SubscriberDeliveryClient.NotAvailable ex) {
            LOG.warn("Subscriber set-up: {}", ex.getMessage(), ex.getCause());
            return error(503, ex.getMessage());
        } catch (Exception ex) {
            LOG.error("Subscriber set-up failed", ex);
            return error(500, "It didn't work: " + ex.getMessage() + ". The DDS UI log has the detail.");
        }
    }

    private static Response done(String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", message);
        return Response.ok(body).build();
    }

    private static Response error(int status, String message) {
        return Response.status(status).type(MediaType.APPLICATION_JSON).entity(Map.of("error", message)).build();
    }
}
