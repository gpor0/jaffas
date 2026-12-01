package com.github.gpor0.jaffas.exceptions.mappers;

import com.github.gpor0.jaffas.context.Environment;
import com.github.gpor0.jaffas.context.EnvironmentEnum;
import com.github.gpor0.jaffas.exceptions.UnknownManagedException;
import com.github.gpor0.jaffas.exceptions.model.ApiFault;
import com.github.gpor0.jaffas.exceptions.model.ApiFaultDetails;
import com.github.gpor0.jaffas.exceptions.model.ApiFaultRequest;
import com.github.gpor0.jaffas.rest.R;
import com.github.gpor0.jooreo.RequestContextProxy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.NotSupportedException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.*;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.*;
import java.util.stream.Collectors;

public abstract class BaseExceptionMapper {

    protected final static Logger LOG = LoggerFactory.getLogger("com.github.gpor0.commons.Exceptions");

    @Context
    protected HttpHeaders headers;

    @Context
    protected Request request;

    @Context
    protected UriInfo uriInfo;

    @Inject
    protected Environment environment;

    @Inject
    protected RequestContextProxy requestContextProxy;

    public static Set<Class<?>> getExceptionMappers() {
        final Set<Class<?>> result = new HashSet<>();

        result.add(ConflictExceptionMapper.class);
        result.add(ConstraintViolationExceptionMapper.class);
        result.add(DataAccessExceptionMapper.class);
        result.add(DataChangedExceptionMapper.class);
        result.add(ForbiddenExceptionMapper.class);
        result.add(IntegrationExceptionMapper.class);
        result.add(InvalidParameterExceptionMapper.class);
        result.add(MethodNotAllowedExceptionMapper.class);
        result.add(MissingPropertyExceptionMapper.class);
        result.add(NotImplementedExceptionMapper.class);
        result.add(ResourceNotFoundExceptionMapper.class);
        result.add(ServiceExceptionMapper.class);
        result.add(UnauthorizedExceptionMapper.class);
        result.add(UnsupportedOperationExceptionMapper.class);

        return result;
    }

    static final String HIDDEN_HEADER_VALUE = "hidden ******";

    private static final Set<String> SENSITIVE_HEADERS = Set.of("authorization", "proxy-authorization", "cookie", "set-cookie",
            "x-api-key", "x-auth-token", "x-csrf-token", "x-xsrf-token");

    /**
     * Flattens request headers and masks credentials. Header names are case-insensitive (HTTP/2 sends them lowercase),
     * so the returned map is case-insensitive too.
     */
    static Map<String, String> sanitizeHeaders(Map<String, List<String>> requestHeaders) {
        final Map<String, String> headerMap = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (requestHeaders == null) {
            return headerMap;
        }
        requestHeaders.forEach((name, values) -> {
            if (name == null) {
                return;
            }
            String value = SENSITIVE_HEADERS.contains(name.toLowerCase(Locale.ROOT))
                    ? HIDDEN_HEADER_VALUE
                    : (values == null ? "" : String.join(",", values));
            headerMap.merge(name, value, (a, b) -> HIDDEN_HEADER_VALUE.equals(a) ? a : a + "," + b);
        });
        return headerMap;
    }

    /**
     * True when the client accepts JSON: application/json, any +json type (e.g. application/problem+json) or a wildcard.
     * A missing Accept header is reported by JAX-RS as a wildcard.
     */
    static boolean acceptsJson(List<MediaType> acceptableMediaTypes) {
        if (acceptableMediaTypes == null || acceptableMediaTypes.isEmpty()) {
            return true;
        }
        return acceptableMediaTypes.stream().anyMatch(m -> m.isCompatible(MediaType.APPLICATION_JSON_TYPE)
                || (m.getSubtype() != null && m.getSubtype().endsWith("+json")));
    }

    protected Response toResponse(Response.Status status, List<ApiFaultDetails> faultList, Throwable e) {
        return toResponse(status.getStatusCode(), faultList, e);
    }

    protected Response toResponse(int status, List<ApiFaultDetails> faultList, Throwable e) {

        final ApiFault fault = new ApiFault();
        final ApiFaultRequest faultRequest = new ApiFaultRequest();

        final Map<String, String> headerMap = sanitizeHeaders(headers.getRequestHeaders());

        String rUid = requestContextProxy.getCid();
        String ipAddr = headerMap.get("X-Forwarded-For");

        faultRequest.setHeaders(headerMap);
        faultRequest.setrUid(rUid);
        faultRequest.setSourceIp(ipAddr);
        faultRequest.setMethod(request.getMethod());
        faultRequest.setUri(uriInfo.getRequestUri().toString());
        fault.setRequest(faultRequest);
        fault.setDetails(faultList);

        //fail closed: an unknown/unconfigured environment must not leak stack traces
        final EnvironmentEnum env = environment == null ? null : environment.getEnvironment();
        if (e != null && (env == EnvironmentEnum.DEV || env == EnvironmentEnum.TEST || env == EnvironmentEnum.STAGE)) {
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            e.printStackTrace(pw);
            fault.setDebug(sw.toString());
        }

        if (!acceptsJson(headers.getAcceptableMediaTypes())) {
            return Response.status(status).build();
        }

        return Response.status(status).type(MediaType.APPLICATION_JSON_TYPE).entity(fault).build();
    }

    public Response toResponse(Exception e) {
        Response.Status status = Response.Status.INTERNAL_SERVER_ERROR;
        String faultCode = "error.unknown";
        if (e instanceof UnknownManagedException) {
            UnknownManagedException unknownServiceException = (UnknownManagedException) e;
            //this is probably not useful since we should not propagate internal exception details to users...
            faultCode = unknownServiceException.getFaultCode();

            LOG.error(e.getMessage(), e);
        } else if (e instanceof NotFoundException) {
            status = Response.Status.NOT_FOUND;
            faultCode = "error.notFound";
            LOG.error(e.getMessage() + ": " + request.getMethod() + " " + uriInfo.getRequestUri());
        } else if (e instanceof NotSupportedException) {
            LOG.error(e.getMessage());
            return Response.status(Response.Status.UNSUPPORTED_MEDIA_TYPE).entity(e.getMessage()).build();
        } else if (e instanceof WebApplicationException) {
            //keep the status chosen by the JAX-RS runtime/resource (400 bad param, 406 not acceptable, ...) instead of 500
            final int code = ((WebApplicationException) e).getResponse().getStatus();
            final Response.Status webStatus = Response.Status.fromStatusCode(code);
            if (code >= 500 || webStatus == null) {
                LOG.error(e.getMessage(), e);
            } else {
                status = webStatus;
                faultCode = "error." + R.snakeToCamelCase(webStatus.name());
                LOG.warn(e.getMessage() + ": " + request.getMethod() + " " + uriInfo.getRequestUri());
            }
        } else {
            LOG.error(e.getMessage(), e);
        }

        ApiFaultDetails faultDetails = new ApiFaultDetails();
        faultDetails.setFaultCode(faultCode);

        return toResponse(status, Arrays.asList(faultDetails), e);
    }

}
