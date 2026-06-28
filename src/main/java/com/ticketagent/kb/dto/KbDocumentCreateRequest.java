package com.ticketagent.kb.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record KbDocumentCreateRequest(
        @NotBlank @Size(max = 200) String title,
        @NotBlank String content,
        @Size(max = 50) String category
) {}
