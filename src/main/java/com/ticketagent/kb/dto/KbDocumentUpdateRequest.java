package com.ticketagent.kb.dto;

import jakarta.validation.constraints.Size;

public record KbDocumentUpdateRequest(
        @Size(max = 200) String title,
        String content,
        @Size(max = 50) String category
) {}
