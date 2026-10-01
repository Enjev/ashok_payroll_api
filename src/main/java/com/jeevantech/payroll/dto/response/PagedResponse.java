package com.jeevantech.payroll.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.data.domain.Page;

import java.math.BigDecimal;
import java.util.List;

/**
 * Generic paginated response wrapper.
 * Provides consistent pagination metadata across all list endpoints.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PagedResponse<T> {

    private List<T> content;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;
    private boolean first;
    private boolean last;
    private boolean hasNext;
    private boolean hasPrevious;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private BigDecimal totalAmount;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Long finalizedCount;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Long draftCount;

    /**
     * Backward-compatibility alias for currentPage (0-based page index)
     */
    public int getCurrentPage() {
        return page;
    }

    /**
     * Backward-compatibility alias for pageSize
     */
    public int getPageSize() {
        return size;
    }

    /**
     * Create a PagedResponse from a Spring Data Page.
     */
    public static <T> PagedResponse<T> from(Page<T> page) {
        return PagedResponse.<T>builder()
                .content(page.getContent())
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .first(page.isFirst())
                .last(page.isLast())
                .hasNext(page.hasNext())
                .hasPrevious(page.hasPrevious())
                .build();
    }

    /**
     * Create a PagedResponse with mapped content.
     */
    public static <T, R> PagedResponse<R> from(Page<T> page, List<R> mappedContent) {
        return PagedResponse.<R>builder()
                .content(mappedContent)
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .first(page.isFirst())
                .last(page.isLast())
                .hasNext(page.hasNext())
                .hasPrevious(page.hasPrevious())
                .build();
    }
}

