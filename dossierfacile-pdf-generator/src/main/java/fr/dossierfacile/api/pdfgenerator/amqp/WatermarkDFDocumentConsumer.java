package fr.dossierfacile.api.pdfgenerator.amqp;

import fr.dossierfacile.api.pdfgenerator.service.interfaces.DocumentService;
import fr.dossierfacile.api.pdfgenerator.service.interfaces.PdfGeneratorService;
import fr.dossierfacile.common.entity.StorageFile;
import fr.dossierfacile.common.entity.messaging.QueueName;
import fr.dossierfacile.common.service.interfaces.QueueMessageService;
import fr.dossierfacile.common.utils.JobContextUtil;
import fr.dossierfacile.logging.job.LogAggregator;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.io.FileNotFoundException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class WatermarkDFDocumentConsumer {
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 30;

    private final LogAggregator logAggregator;
    private final PdfGeneratorService pdfGeneratorService;
    private final DocumentService documentService;
    private final QueueMessageService queueMessageService;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    @Value("${document.pdf-generation.delay.ms}")
    private Long documentPdfGenerationDelay;
    @Value("${document.pdf-generation.timeout.ms}")
    private Long documentPdfGenerationTimeout;

    // Start polling once the application is ready, so pollers do not create beans during startup
    // or process messages before the HTTP port is open.
    @EventListener(ApplicationReadyEvent.class)
    public void startConsumer() {
        scheduler.scheduleAtFixedRate(this::receiveDocument, 0, 2, TimeUnit.SECONDS);
    }

    // Stop polling and let the current message finish. A message interrupted mid-processing
    // stays in PROCESSING and is never picked up again.
    @PreDestroy
    public void stopConsumer() {
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                log.warn("Consumer still processing a message after {}s, stopping anyway", SHUTDOWN_TIMEOUT_SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void receiveDocument() {
        try {
            queueMessageService.consume(
                    QueueName.QUEUE_DOCUMENT_WATERMARK_PDF,
                    documentPdfGenerationDelay,
                    documentPdfGenerationTimeout,
                    (msg) -> {
                        long executionTimestamp = System.currentTimeMillis();
                        StorageFile watermarkFile = null;
                        try {
                            watermarkFile = pdfGeneratorService.generateBOPdfDocument(msg.getDocumentId());
                        } catch (FileNotFoundException e) {
                            throw new RuntimeException(e);
                        }
                        documentService.saveWatermarkFileAt(executionTimestamp, watermarkFile, msg.getDocumentId());
                    }, (jobContext -> {
                        log.info("Ending processing");
                        logAggregator.sendWorkerLogs(
                                jobContext.getProcessId(),
                                ActionType.DOCUMENT_WATERMARK.name(),
                                jobContext.getStartTime(),
                                JobContextUtil.prepareJobAttributes(jobContext)
                        );
                    }));
        } catch (Exception e) {
            log.error("Unable to consume the message queue");
        }
    }
}
