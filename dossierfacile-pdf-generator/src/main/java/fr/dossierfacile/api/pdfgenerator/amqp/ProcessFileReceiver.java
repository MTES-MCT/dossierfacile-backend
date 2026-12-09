package fr.dossierfacile.api.pdfgenerator.amqp;

import fr.dossierfacile.api.pdfgenerator.service.interfaces.ProcessFileService;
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

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
@RequiredArgsConstructor
public class ProcessFileReceiver {

    private static final long SHUTDOWN_TIMEOUT_SECONDS = 30;

    private final QueueMessageService queueMessageService;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final LogAggregator logAggregator;
    private final ProcessFileService processFileService;

    @Value("${file.minify.timeout.ms:40000}")
    private Long fileMinifyTimeout;

    // Start polling once the application is ready, so pollers do not create beans during startup
    // or process messages before the HTTP port is open.
    @EventListener(ApplicationReadyEvent.class)
    public void startConsumer() {
        scheduler.scheduleAtFixedRate(this::receiveFile, 0, 2, TimeUnit.SECONDS);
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

    private void receiveFile() {
        try {
            queueMessageService.consume(QueueName.QUEUE_FILE_PROCESSING,
                    0,
                    fileMinifyTimeout,
                    (message) -> {
                        log.info("Received {} to process : {}", ActionType.PROCESS_FILE.name(), message.getFileId());
                        processFileService.process(message.getFileId());
                    },
                    (jobContext) -> {
                        log.info("Ending processing");
                        logAggregator.sendWorkerLogs(
                                jobContext.getProcessId(),
                                ActionType.PROCESS_FILE.name(),
                                jobContext.getStartTime(),
                                JobContextUtil.prepareJobAttributes(jobContext)
                        );
                    });
        } catch (Exception e) {
            log.error("Unable to consume the message queue");
        }
    }
}
