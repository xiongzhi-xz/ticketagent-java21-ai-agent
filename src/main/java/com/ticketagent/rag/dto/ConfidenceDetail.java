package com.ticketagent.rag.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 三票否决详情。
 * 每一票记录是否通过 + 具体值。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ConfidenceDetail(
        VectorVote vectorVote,
        CitationVote citationVote,
        LlmVote llmVote
) {

    public record VectorVote(
            boolean passed,
            double maxSimilarity,
            double threshold
    ) {}

    public record CitationVote(
            boolean passed,
            int citationCount
    ) {}

    public record LlmVote(
            boolean passed,
            String label
    ) {}
}
