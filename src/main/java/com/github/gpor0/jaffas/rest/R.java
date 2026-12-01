package com.github.gpor0.jaffas.rest;

import com.github.gpor0.jooreo.Jooreo;
import com.github.gpor0.jooreo.operations.DataOperation;
import com.github.gpor0.jooreo.operations.FilterOperation;
import com.github.gpor0.jooreo.operations.OrderByOperation;

import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.UriInfo;
import org.jooq.Condition;
import org.jooq.Record;
import org.jooq.Table;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Author: gpor0
 */
public class R {

    public static final Pattern FILTER_PATTERN = Pattern.compile("(\\[[^\\[]*\\]|[^,])+");

    public static final String TOTAL_COUNT_HEADER = "X-Total-Count";
    public static final String HAS_NEXT_HEADER = "X-Has-Next";
    public static final String CURSOR_REF_HEADER = "X-Cursor-Ref";


    public static URI buildCreatedLink(final UriInfo uri, final Object createdId) {

        return uri.getAbsolutePathBuilder().path(createdId.toString())
                .build();
    }

    public static Optional<FilterOperation> getFilterOperation(UriInfo uri, String fieldName) {
        return Stream.of(buildOperations(uri))
                .filter(op -> op instanceof FilterOperation)
                .map(op -> (FilterOperation) op).filter(op -> fieldName.equals(op.getField())).findFirst();
    }

    public static DataOperation[] buildOperations(UriInfo uri) {

        final MultivaluedMap<String, String> queryParameters = rawQueryParameters(uri);
        String order = queryParameters.getFirst("order");

        Stream<DataOperation> orderByOpsStream;
        if (order != null && !order.isBlank()) {
            orderByOpsStream = Stream.of(order.split(",")).map(f -> URLDecoder.decode(f, StandardCharsets.UTF_8)).map(OrderByOperation::parse);
        } else {
            orderByOpsStream = Stream.empty();
        }

        String filter = queryParameters.getFirst("filter");

        Stream<DataOperation> filterOpsStream;
        if (filter != null && !filter.isBlank()) {
            filterOpsStream = FILTER_PATTERN.matcher(filter).results().map(MatchResult::group).map(f -> URLDecoder.decode(f, StandardCharsets.UTF_8)).map(FilterOperation::parse);
        } else {
            filterOpsStream = Stream.empty();
        }

        return Stream.concat(filterOpsStream, orderByOpsStream).toArray(DataOperation[]::new);
    }

    public static String snakeToCamelCase(String s) {
        String[] parts = s.toLowerCase().split("_");
        StringBuilder camelCaseString = new StringBuilder();
        for (String part : parts) {
            //consecutive or leading underscores produce empty parts
            if (part.isEmpty()) {
                continue;
            }
            if (camelCaseString.length() == 0) {
                camelCaseString.append(part);
            } else {
                camelCaseString.append(part.substring(0, 1).toUpperCase()).append(part.substring(1));
            }
        }
        return camelCaseString.toString();
    }

    /**
     * Returns information whether str is null, empty or contains only blank spaces
     *
     * @param str
     * @return
     */
    public static boolean isBlank(final String str) {
        return str == null || str.isBlank();
    }

    /**
     * Returns all elements found in set1 and not found in set2
     *
     * @param set1
     * @param set2
     * @return
     */
    public static <T> Set<T> difference(Set<T> set1, Set<T> set2) {
        return set1.stream().filter(Predicate.not(set2::contains)).collect(Collectors.toSet());
    }

    private static MultivaluedMap<String, String> rawQueryParameters(UriInfo uriInfo) {
        MultivaluedMap<String, String> result = new MultivaluedHashMap<>();
        String query = uriInfo.getRequestUri().getRawQuery();
        if (query == null || query.isEmpty()) {
            return result;
        }
        for (String pair : query.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            if (eq < 0) {
                result.add(pair, "");
            } else {
                result.add(pair.substring(0, eq), pair.substring(eq + 1));
            }
        }
        return result;
    }

    public static List<Condition> getFilterFields(Table<? extends Record> table, String filterPrefix, DataOperation... operations) {
        if (operations == null || filterPrefix == null) {
            return List.of();
        }
        final String prefix = filterPrefix.endsWith(".") ? filterPrefix.substring(0, filterPrefix.length() - 1) : filterPrefix;

        return Stream.of(operations)
                .filter(operation -> operation != null && operation.getClass() == FilterOperation.class)
                .map(operation -> (FilterOperation) operation)
                .filter(op -> op.getField() != null)
                .filter(op -> {
                    String[] path = op.getField().split("\\.");
                    return path.length >= 2 && prefix.equals(path[path.length - 2]);
                })
                .map(op -> {
                    String field = op.getField().substring(op.getField().lastIndexOf('.') + 1);
                    return new FilterOperation(field, op.getOperation(), op.getValue());
                })
                .map(op -> Jooreo.buildCondition(table, op)).collect(Collectors.toList());
    }
}
