package com.github.gpor0.jaffas.exceptions.mappers;

import com.github.gpor0.jaffas.exceptions.model.ApiFaultDetails;
import com.github.gpor0.jooreo.exceptions.ConflictException;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

@Provider
@ApplicationScoped
public class ConflictExceptionMapper extends BaseExceptionMapper implements ExceptionMapper<ConflictException> {


    @Override
    public Response toResponse(ConflictException e) {

        final ApiFaultDetails faultDetails = new ApiFaultDetails();
        faultDetails.setFaultCode(e.getFaultCode());

        final Map<String, String> fieldMap = new HashMap<>();

        String field = e.getField();
        Object value = e.getValue();
        Object[] fieldValues = e.getFieldValues();

        //a null key cannot be serialized to JSON and would turn the 409 into a 500
        if (field != null) {
            fieldMap.put(field, Objects.toString(value, null));
        }

        if (fieldValues != null) {
            for (int i = 0; i + 1 < fieldValues.length; i = i + 2) {
                fieldMap.put(String.valueOf(fieldValues[i]), Objects.toString(fieldValues[i + 1], null));
            }
        }

        faultDetails.setFields(fieldMap);

        LOG.error(e.getMessage());
        LOG.debug(e.getMessage(), e);

        return toResponse(Response.Status.CONFLICT, Arrays.asList(faultDetails), e);
    }

}
