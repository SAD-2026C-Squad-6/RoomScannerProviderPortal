package shrinejar.roomscanner_catalogueservice.search;

import java.util.List;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class SearchTermRepository {

    private final JdbcClient catalogueDBClient;

    SearchTermRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient) {
        this.catalogueDBClient = catalogueDBClient;
    }

    /** Lower case, without accents or punctuation, exactly as provider names and search terms are stored. */
    String toSearchText(String typed) {
        return catalogueDBClient
            .sql("SELECT search_text(:typed)")
            .param("typed", typed.replace('\0', ' '))   // PostgreSQL text cannot hold NUL
            .query(String.class)
            .single();
    }

    /** Every search term that appears in the text as whole words. The text starts and ends with a space. */
    List<SearchTerm> findTermsIn(String text) {
        return catalogueDBClient
            .sql("SELECT term, code_type, code FROM search_term WHERE strpos(:text, ' ' || term || ' ') > 0")
            .param("text", text)
            .query(SearchTerm.class)
            .list();
    }
}
