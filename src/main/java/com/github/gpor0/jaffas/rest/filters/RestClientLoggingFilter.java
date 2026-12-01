package com.github.gpor0.jaffas.rest.filters;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.ws.rs.client.*;

public class RestClientLoggingFilter implements ClientRequestFilter, ClientResponseFilter {

    protected final static Logger LOG = LoggerFactory.getLogger(RestClientLoggingFilter.class);

    @Override
    public void filter(ClientRequestContext clientRequestContext) {
        //never log headers or entity: requests carry credentials (Authorization) and tokens
        LOG.info("client req {} {}", clientRequestContext.getMethod(), clientRequestContext.getUri());
    }

    @Override
    public void filter(ClientRequestContext clientRequestContext, ClientResponseContext clientResponseContext) {
        LOG.info("client resp {} {} -> {}", clientRequestContext.getMethod(), clientRequestContext.getUri(), clientResponseContext.getStatus());
    }
}
