package com.rag.system.unit;

import com.rag.system.service.retrieval.RetrievalService;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for RetrievalService.
 * Mocks the ContentRetriever to test delegation and result mapping.
 */
@ExtendWith(MockitoExtension.class)
class RetrievalServiceTest {

    @Mock
    ContentRetriever contentRetriever;

    @InjectMocks
    RetrievalService retrievalService;

    @Test
    void retrieve_delegatesToContentRetriever() {
        TextSegment segment = TextSegment.from("Qdrant is a vector database.");
        when(contentRetriever.retrieve(any(Query.class)))
                .thenReturn(List.of(Content.from(segment)));

        List<TextSegment> results = retrievalService.retrieve("What is Qdrant?");

        assertThat(results).hasSize(1);
        assertThat(results.get(0).text()).contains("Qdrant");
        verify(contentRetriever).retrieve(any(Query.class));
    }

    @Test
    void retrieve_emptyResult_returnsEmptyList() {
        when(contentRetriever.retrieve(any(Query.class))).thenReturn(List.of());

        List<TextSegment> results = retrievalService.retrieve("unknown question");

        assertThat(results).isEmpty();
    }
}
