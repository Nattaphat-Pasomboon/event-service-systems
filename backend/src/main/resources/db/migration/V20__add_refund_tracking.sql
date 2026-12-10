-- REQ-27 ติดตามการคืนเงิน: การเตือน คำร้องเรียนของผู้ค้า และประวัติ
ALTER TABLE refund
    ADD COLUMN reminded_at         DATETIME(6) NULL,
    ADD COLUMN overdue_notified_at DATETIME(6) NULL,
    ADD COLUMN complaint           TEXT NULL,
    ADD COLUMN complained_at       DATETIME(6) NULL,
    ADD COLUMN case_id             CHAR(36) NULL,
    ADD CONSTRAINT fk_refund_case FOREIGN KEY (case_id) REFERENCES transaction_case (id);

-- เคสจากคำร้องเรียนรวมผู้ค้าหลายรายของผู้จัดงานคนเดียว จึงไม่มี vendor
ALTER TABLE transaction_case MODIFY vendor_id CHAR(36) NULL;

CREATE TABLE refund_history (
    id         CHAR(36)    NOT NULL,
    refund_id  CHAR(36)    NOT NULL,
    action     ENUM('CREATED','REMINDED','OVERDUE','REFUNDED','COMPLAINED') NOT NULL,
    actor_id   CHAR(36)    NULL,
    detail     TEXT        NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_refund_history_refund (refund_id, created_at),
    CONSTRAINT fk_refund_history_refund FOREIGN KEY (refund_id) REFERENCES refund (id) ON DELETE CASCADE,
    CONSTRAINT fk_refund_history_actor  FOREIGN KEY (actor_id)  REFERENCES user_account (id)
);

INSERT INTO refund_history (id, refund_id, action, created_at)
SELECT UUID(), id, 'CREATED', created_at FROM refund WHERE created_at IS NOT NULL;

INSERT INTO refund_history (id, refund_id, action, actor_id, created_at)
SELECT UUID(), id, 'REFUNDED', refunded_by, refunded_at FROM refund WHERE status = 'REFUNDED';
