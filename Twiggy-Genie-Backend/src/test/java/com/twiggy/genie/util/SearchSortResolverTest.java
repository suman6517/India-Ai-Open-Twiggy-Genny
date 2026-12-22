package com.twiggy.genie.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.twiggy.genie.exception.InvalidSearchParameterException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

class SearchSortResolverTest {

    private static final Map<String, String> FIELDS = Map.of(
            "id", "id",
            "name", "name",
            "rating", "rating");
    private static final Sort DEFAULT = Sort.by(Sort.Order.desc("rating"), Sort.Order.asc("id"));

    @Test
    void returnsDefaultForBlankSort() {
        assertThat(SearchSortResolver.resolve(null, FIELDS, DEFAULT)).isEqualTo(DEFAULT);
        assertThat(SearchSortResolver.resolve(" ", FIELDS, DEFAULT)).isEqualTo(DEFAULT);
    }

    @Test
    void resolvesDirectionCaseInsensitivelyAndAddsIdTieBreaker() {
        Sort sort = SearchSortResolver.resolve("Rating,DESC", FIELDS, DEFAULT);

        assertThat(sort).containsExactly(
                Sort.Order.desc("rating"), Sort.Order.asc("id"));
    }

    @Test
    void doesNotDuplicateIdTieBreaker() {
        Sort sort = SearchSortResolver.resolve("id,desc", FIELDS, DEFAULT);

        assertThat(sort).containsExactly(Sort.Order.desc("id"));
    }

    @Test
    void rejectsUnknownFieldAndDirection() {
        assertThatThrownBy(() -> SearchSortResolver.resolve("price", FIELDS, DEFAULT))
                .isInstanceOf(InvalidSearchParameterException.class)
                .hasMessageContaining("Unsupported sort field");
        assertThatThrownBy(() -> SearchSortResolver.resolve("rating,sideways", FIELDS, DEFAULT))
                .isInstanceOf(InvalidSearchParameterException.class)
                .hasMessageContaining("Sort direction");
        assertThatThrownBy(() -> SearchSortResolver.resolve("rating,desc,extra", FIELDS, DEFAULT))
                .isInstanceOf(InvalidSearchParameterException.class)
                .hasMessageContaining("Sort must use");
    }
}
