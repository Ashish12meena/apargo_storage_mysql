package com.apargo.services.storage.api.common.dto.response;

import java.util.List;

/**
 * {@code data} of a list endpoint: {@code {items, pagination: {size, nextCursor, hasNext}}}.
 *
 * <p>Cursor, not page numbers: offset paging slows down with depth, and a total would need a
 * {@code COUNT(*)} over the tenant's files on every request. The cursor is opaque to clients.
 */
public record PageResponse<T>(List<T> items, CursorPagination pagination) {

    /**
     * @param size       page size used
     * @param nextCursor send as {@code cursor} for the next page; null on the last page
     * @param hasNext    false on the last page
     */
    public record CursorPagination(int size, String nextCursor, boolean hasNext) {
    }
}
