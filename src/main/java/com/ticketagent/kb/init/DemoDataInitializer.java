package com.ticketagent.kb.init;

import com.ticketagent.kb.entity.KbChunk;
import com.ticketagent.kb.entity.KbDocument;
import com.ticketagent.kb.repository.KbChunkRepository;
import com.ticketagent.kb.repository.KbDocumentRepository;
import com.ticketagent.kb.service.ChunkService;
import com.ticketagent.kb.service.EmbeddingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class DemoDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

    private final KbDocumentRepository documentRepository;
    private final KbChunkRepository chunkRepository;
    private final ChunkService chunkService;
    private final EmbeddingService embeddingService;

    @Value("${ticketagent.demo.init-embed-on-startup:false}")
    private boolean autoEmbed;

    public DemoDataInitializer(KbDocumentRepository documentRepository,
                               KbChunkRepository chunkRepository,
                               ChunkService chunkService,
                               EmbeddingService embeddingService) {
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.chunkService = chunkService;
        this.embeddingService = embeddingService;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<KbDocument> documents = documentRepository.findAll();
        if (documents.isEmpty()) {
            log.info("No knowledge documents found, skipping demo data initialization");
            return;
        }

        int chunkedCount = 0;
        int embeddedCount = 0;

        for (KbDocument doc : documents) {
            long existingChunks = chunkRepository.countByDocumentId(doc.getId());

            // 有 chunk 但未 embedding → 补 embedding
            if (existingChunks > 0 && autoEmbed) {
                long embeddedChunks = chunkRepository.countEmbeddedByDocumentId(doc.getId());
                if (embeddedChunks < existingChunks) {
                    log.info("Embedding {} chunks for document: {} ({} already embedded)",
                            existingChunks - embeddedChunks, doc.getTitle(), embeddedChunks);
                    embeddingService.embedDocument(doc.getId());
                    embeddedCount += (int) (existingChunks - embeddedChunks);
                }
                continue;
            }

            // 无 chunk → 切片 + 可选 embedding
            if (existingChunks == 0) {
                log.info("Chunking document: [{}] {}", doc.getId(), doc.getTitle());
                List<KbChunk> chunks = chunkService.chunkDocument(doc.getId());
                chunkedCount += chunks.size();

                if (autoEmbed) {
                    log.info("Embedding {} chunks for document: {}", chunks.size(), doc.getTitle());
                    embeddingService.embedDocument(doc.getId());
                    embeddedCount += chunks.size();
                }
            }
        }

        log.info("Demo data initialization complete: {} chunks created, {} chunks embedded",
                chunkedCount, embeddedCount);
    }
}
