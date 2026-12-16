package org.endeavourhealth.ui.endpoints;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.endeavourhealth.ui.security.Roles;
import org.endeavourhealth.ui.subscriberdelivery.SubscriberDeliveryClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * The "Subscriber Delivery" pages: new subscribers delivered by vhp-subscriber (the existing ones stay on Remote
 * Filing). A narrow pass-through to vhp-subscriber's admin API with the user's own token, so vhp-subscriber decides
 * and records who did what. Only the listed paths are passed on.
 */
@Path("/subscriberDelivery")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({Roles.USER, Roles.ADMIN})
public class SubscriberDeliveryEndpoint {

    private static final Logger LOG = LoggerFactory.getLogger(SubscriberDeliveryEndpoint.class);

    /** What may be read: the list, open alerts, and a subscriber's detail, ledger, one bundle, settings, actions and last data. */
    static final Pattern READABLE = Pattern.compile("subscribers(/alerts|/signingKey|/\\d{1,9}(/(bundles(/\\d{1,18})?|settings|actions|lastData|credential|receiverKit|audit(/lookups)?))?)?");
    private static final Pattern QUERY = Pattern.compile("[A-Za-z0-9_=&-]{0,200}");

    @GET
    @Path("/{path: subscribers(/.*)?}")
    public Response read(@PathParam("path") String path, @Context UriInfo uri, @HeaderParam("Authorization") String authorization) {
        if (!READABLE.matcher(path).matches()) {
            return error(404, "Not a Subscriber Delivery path: " + path);
        }
        String query = uri.getRequestUri().getRawQuery();
        if (query != null && !QUERY.matcher(query).matches()) {
            return error(400, "Unexpected query: " + query);
        }
        return pass("GET", path + (query == null || query.isEmpty() ? "" : "?" + query), authorization, null);
    }

    @POST
    @Path("/subscribers/{id: \\d{1,9}}/{action: pause|resume|retry|replay}")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ADMIN)
    public Response act(@PathParam("id") int id, @PathParam("action") String action, @HeaderParam("Authorization") String authorization,
                        String body) {
        return pass("POST", "subscribers/" + id + "/" + action, authorization, body == null || body.isBlank() ? "{}" : body);
    }

    /** Set-up (step 4b): a new SFTP key for the subscriber, and testing the connection (which connects out: admin only). */
    @POST
    @Path("/subscribers/{id: \\d{1,9}}/{action: credential/key|testConnection}")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ADMIN)
    public Response setUp(@PathParam("id") int id, @PathParam("action") String action, @HeaderParam("Authorization") String authorization,
                          String body) {
        return pass("POST", "subscribers/" + id + "/" + action, authorization, body == null || body.isBlank() ? "{}" : body);
    }

    /** Set-up (step 4b): the SFTP password the receiver gave. Passed on, never logged or returned. */
    @PUT
    @Path("/subscribers/{id: \\d{1,9}}/credential/password")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ADMIN)
    public Response setPassword(@PathParam("id") int id, @HeaderParam("Authorization") String authorization, String body) {
        return pass("PUT", "subscribers/" + id + "/credential/password", authorization, body == null || body.isBlank() ? "{}" : body);
    }

    /**
     * The audit (vhp-subscriber step 5): verifying the files, and the re-identification lookups, which vhp-subscriber
     * allows only with the restricted role vhp_subscriber_audit. Patient and pseudo ids are in the body: never logged here.
     */
    @POST
    @Path("/subscribers/{id: \\d{1,9}}/audit/{action: verify|patient|pseudo}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response audit(@PathParam("id") int id, @PathParam("action") String action, @HeaderParam("Authorization") String authorization,
                          String body) {
        return pass("POST", "subscribers/" + id + "/audit/" + action, authorization, body == null || body.isBlank() ? "{}" : body);
    }

    @PUT
    @Path("/subscribers/{id: \\d{1,9}}/settings")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ADMIN)
    public Response saveSettings(@PathParam("id") int id, @HeaderParam("Authorization") String authorization, String body) {
        return pass("PUT", "subscribers/" + id + "/settings", authorization, body == null || body.isBlank() ? "{}" : body);
    }

    private static Response pass(String method, String path, String authorization, String body) {
        try {
            SubscriberDeliveryClient.Answer answer = SubscriberDeliveryClient.get().call(method, path, authorization, body);
            if (answer.status() == 401) {
                //the user got past the DDS UI's valve with this token, so vhp-subscriber's valve disagrees: a set-up problem, not the user's
                LOG.error("vhp-subscriber refused a DDS UI user's token (HTTP 401) for {} {}. Its Casdoor 'auth' row must accept tokens issued to the DDS UI",
                        method, path);
                return error(502, "vhp-subscriber didn't accept your sign-in (HTTP 401). This is a set-up problem: see the DDS UI README, 'Subscriber Delivery'");
            }
            if (answer.status() == 403) {
                return error(403, path.contains("/audit/") && !path.endsWith("/verify")
                        ? "vhp-subscriber says you don't have the role for this: audit lookups need vhp_subscriber_audit"
                        : "vhp-subscriber says you don't have the role for this (vhp_ui_admin to change things, vhp_ui_user to look)");
            }
            return Response.status(answer.status()).type(MediaType.APPLICATION_JSON).entity(answer.body()).build();
        } catch (SubscriberDeliveryClient.NotAvailable ex) {
            LOG.warn("Subscriber Delivery: {}", ex.getMessage(), ex.getCause());
            return error(503, ex.getMessage());
        }
    }

    private static Response error(int status, String message) {
        return Response.status(status).type(MediaType.APPLICATION_JSON).entity(Map.of("error", message)).build();
    }
}
