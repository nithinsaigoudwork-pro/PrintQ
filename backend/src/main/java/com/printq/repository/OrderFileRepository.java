package com.printq.repository;

import com.printq.entity.OrderFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface OrderFileRepository extends JpaRepository<OrderFile, UUID> {

    List<OrderFile> findByExpiresAtBeforeAndS3KeyIsNotNull(OffsetDateTime cutoff);
}
