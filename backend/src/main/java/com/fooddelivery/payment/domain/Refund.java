package com.fooddelivery.payment.domain;

import java.util.UUID;

import com.fooddelivery.common.persistence.BaseAuditedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "refunds")
@Getter
@Setter
@NoArgsConstructor
public class Refund extends BaseAuditedEntity {

    @Column(name = "order_id", nullable = false, unique = true)
    private UUID orderId;

    @Column(name = "amount_in_cents", nullable = false)
    private long amountInCents;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private RefundStatus status = RefundStatus.PENDING;

    @Column(name = "psp_refund_id", length = 64)
    private String pspRefundId;

    @Column(name = "reason", length = 300)
    private String reason;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "attempts", nullable = false)
    private int attempts = 0;
}
