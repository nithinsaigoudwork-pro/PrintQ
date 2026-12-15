package com.printq.service;

import com.printq.entity.OrderFile;
import com.printq.entity.PrintOrder;
import com.printq.repository.OrderFileRepository;
import com.printq.repository.PrintOrderRepository;
import com.printq.storage.StorageService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

@Service
public class FileCleanupService {

    private final OrderFileRepository orderFileRepository;
    private final PrintOrderRepository orderRepository;
    private final StorageService storageService;

    public FileCleanupService(
            OrderFileRepository orderFileRepository,
            PrintOrderRepository orderRepository,
            StorageService storageService) {
        this.orderFileRepository = orderFileRepository;
        this.orderRepository = orderRepository;
        this.storageService = storageService;
    }

    @Transactional
    public void deleteOrderFiles(PrintOrder order) {
        if (order.getFilesDeletedAt() != null) {
            return;
        }
        for (OrderFile file : order.getFiles()) {
            storageService.deleteObject(file.getS3Key());
            storageService.deleteObject(file.getCompositeS3Key());
            file.setS3Key(null);
            file.setCompositeS3Key(null);
        }
        order.setFilesDeletedAt(OffsetDateTime.now());
        orderRepository.save(order);
    }

    /**
     * Automatically deletes any remaining files older than 24 hours.
     */
    @Scheduled(fixedDelay = 300_000)
    @Transactional
    public void purgeExpiredFiles() {
        List<OrderFile> expired = orderFileRepository.findByExpiresAtBeforeAndS3KeyIsNotNull(OffsetDateTime.now());
        for (OrderFile file : expired) {
            storageService.deleteObject(file.getS3Key());
            storageService.deleteObject(file.getCompositeS3Key());
            file.setS3Key(null);
            file.setCompositeS3Key(null);
            orderFileRepository.save(file);
        }
    }
}
