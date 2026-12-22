package io.github.priyanarora.qeue.registrationservice.web;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Builds the page request every paged list uses. */
public final class Paging {
    private Paging() {
    }

    /** Keeps the requested page and size but drops any client sort, and caps the page so its offset fits an int. */
    public static Pageable fixedOrder(Pageable page, Sort order) {
        int lastPage = Integer.MAX_VALUE / page.getPageSize();
        return PageRequest.of(Math.min(page.getPageNumber(), lastPage), page.getPageSize(), order);
    }
}
