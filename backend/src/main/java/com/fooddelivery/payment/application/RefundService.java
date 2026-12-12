package com.fooddelivery.payment.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.fooddelivery.common.event.RefundFailedEvent;
import com.fooddelivery.common.event.RefundProcessedEvent;
import com.fooddelivery.order.application.OrderPaymentLookupPort;
import com.fooddelivery.payment.domain.Refund;
import com.fooddelivery.payment.domain.RefundStatus;
import com.fooddelivery.payment.infrastructure.RefundRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class RefundService implements RefundPort {

    private final RefundRepository refundRepository;
    private final PaymentGateway paymentGateway;
    private final OrderPaymentLookupPort orderPaymentLookupPort;
    private final PlatformTransactionManager transactionManager;
    private final ApplicationEventPublisher eventPublisher;

    @Value("${app.refunds.max-attempts:5}")
    private int maxAttempts = 5;

    @Override
    @Transactional
    public void createPendingRefund(UUID orderId, long amountInCents, String reason) {
        if (orderId == null || amountInCents <= 0) {
            return;
        }
        if (refundRepository.findByOrderId(orderId).isPresent()) {
            return;
        }
        Refund refund = new Refund();
        refund.setOrderId(orderId);
        refund.setAmountInCents(amountInCents);
        refund.setStatus(RefundStatus.PENDING);
        refund.setReason(truncate(reason, 300));
        refund.setAttempts(0);
        try {
            refundRepository.saveAndFlush(refund);
        } catch (DataIntegrityViolationException duplicate) {
            log.debug("Refund row already created concurrently for order {}", orderId);
        }
    }

    public void processRefund(UUID orderId, String pspPaymentId) {
        if (orderId == null) {
            return;
        }
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(status -> processSingleInNewTx(orderId, pspPaymentId));
    }

    public int retryPendingRefunds() {
        List<Refund> candidates = refundRepository.findByStatusInAndAttemptsLessThanOrderByUpdatedAtAsc(
                List.of(RefundStatus.PENDING, RefundStatus.FAILED),
                maxAttempts
        );
        int attempted = 0;
        for (Refund candidate : candidates) {
            processRefund(candidate.getOrderId(), null);
            attempted++;
        }
        return attempted;
    }

    private void processSingleInNewTx(UUID orderId, String pspPaymentId) {
        Refund refund = refundRepository.findByOrderId(orderId).orElse(null);
        if (refund == null) {
            return;
        }
        if (refund.getStatus() == RefundStatus.PROCESSED) {
            log.debug("Skipping refund for order {}: already PROCESSED", orderId);
            return;
        }
        if (refund.getAttempts() >= maxAttempts) {
            log.warn("Skipping refund retry for order {}: max attempts ({}) reached", orderId, maxAttempts);
            return;
        }

        String resolvedPaymentId = (pspPaymentId != null && !pspPaymentId.isBlank())
                ? pspPaymentId
                : orderPaymentLookupPort.findPspPaymentId(orderId).orElse(null);

        refund.setAttempts(refund.getAttempts() + 1);

        if (resolvedPaymentId == null || resolvedPaymentId.isBlank()) {
            refund.setStatus(RefundStatus.FAILED);
            refund.setFailureReason("Missing PSP payment id");
            refundRepository.save(refund);
            log.warn("Refund for order {} marked FAILED: missing PSP payment id", orderId);
            publishRefundFailed(orderId, refund.getAmountInCents(), refund.getFailureReason());
            return;
        }

        try {
            PaymentGateway.PspRefund result = paymentGateway.refund(resolvedPaymentId, refund.getAmountInCents());
            refund.setStatus(RefundStatus.PROCESSED);
            refund.setPspRefundId(result.pspRefundId());
            refund.setFailureReason(null);
            refundRepository.save(refund);
            log.info("Refund PROCESSED for order {}: pspRefundId={}", orderId, result.pspRefundId());
            UUID customerId = orderPaymentLookupPort.findCustomerUserId(orderId).orElse(null);
            if (customerId != null) {
                eventPublisher.publishEvent(new RefundProcessedEvent(orderId, customerId, refund.getAmountInCents(), Instant.now()));
            }
        } catch (Exception ex) {
            refund.setStatus(RefundStatus.FAILED);
            String msg = ex.getMessage() != null && !ex.getMessage().isBlank()
                    ? ex.getMessage()
                    : ex.getClass().getSimpleName();
            refund.setFailureReason(truncate(msg, 500));
            refundRepository.save(refund);
            log.warn("Refund FAILED for order {} (attempt {}/{}): {}",
                    orderId, refund.getAttempts(), maxAttempts, refund.getFailureReason());
            publishRefundFailed(orderId, refund.getAmountInCents(), refund.getFailureReason());
        }
    }

    private void publishRefundFailed(UUID orderId, long amountInCents, String failureReason) {
        UUID customerId = orderPaymentLookupPort.findCustomerUserId(orderId).orElse(null);
        if (customerId != null) {
            eventPublisher.publishEvent(new RefundFailedEvent(orderId, customerId, amountInCents, failureReason, Instant.now()));
        }
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }
}
