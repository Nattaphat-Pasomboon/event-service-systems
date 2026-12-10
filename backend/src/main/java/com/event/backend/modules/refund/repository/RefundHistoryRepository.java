package com.event.backend.modules.refund.repository;

import com.event.backend.modules.refund.entity.RefundHistory;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RefundHistoryRepository extends JpaRepository<RefundHistory, UUID> {

    @EntityGraph(attributePaths = "actor")
    List<RefundHistory> findByRefund_IdOrderByCreatedAtAscIdAsc(UUID refundId);
}
