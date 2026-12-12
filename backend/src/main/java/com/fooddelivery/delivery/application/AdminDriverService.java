package com.fooddelivery.delivery.application;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.common.audit.AdminAuditService;
import com.fooddelivery.common.event.DriverSuspendedEvent;
import com.fooddelivery.delivery.api.dto.AdminDriverResponse;
import com.fooddelivery.delivery.domain.DeliveryPartner;
import com.fooddelivery.delivery.domain.DeliveryPartnerStatus;
import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;
import com.fooddelivery.user.application.UserAccountPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminDriverService {

    private final DeliveryPartnerRepository deliveryPartnerRepository;
    private final DriverOnboardingService onboardingService;
    private final UserAccountPort userAccountPort;
    private final AdminAuditService auditService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public Page<AdminDriverResponse> listDrivers(DeliveryPartnerStatus status, Pageable pageable) {
        Page<DeliveryPartner> page = deliveryPartnerRepository.findForAdmin(status, pageable);
        Set<UUID> userIds = page.getContent().stream()
                .map(DeliveryPartner::getUserId)
                .collect(Collectors.toSet());
        Map<UUID, String> names = userAccountPort.findFirstNamesByIds(userIds);
        return page.map(p -> AdminDriverResponse.fromEntity(
                p,
                names.getOrDefault(p.getUserId(), "Driver"),
                p.getStatus() == DeliveryPartnerStatus.BUSY,
                null
        ));
    }

    @Transactional
    public AdminDriverResponse approve(UUID driverId, UUID actorUserId) {
        onboardingService.approveDriver(driverId);
        DeliveryPartner partner = deliveryPartnerRepository.findById(driverId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Driver profile not found"));
        auditService.record(actorUserId, "DRIVER_APPROVE", "DRIVER", driverId, null);
        return toResponse(partner, false, null);
    }

    @Transactional
    public AdminDriverResponse suspend(UUID driverId, UUID actorUserId, String rawReason) {
        String reason = rawReason == null ? "" : rawReason.trim();
        if (reason.isEmpty() || reason.length() > 300) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reason must be between 1 and 300 characters");
        }
        DeliveryPartner partner = deliveryPartnerRepository.findById(driverId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Driver profile not found"));

        if (partner.getStatus() == DeliveryPartnerStatus.PENDING_APPROVAL
                || partner.getStatus() == DeliveryPartnerStatus.SUSPENDED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Driver cannot be suspended in status " + partner.getStatus()
            );
        }

        boolean wasBusy = (partner.getStatus() == DeliveryPartnerStatus.BUSY);
        partner.setStatus(DeliveryPartnerStatus.SUSPENDED);
        partner.setSuspensionReason(reason);
        partner.setAvailableSince(null);
        DeliveryPartner saved = deliveryPartnerRepository.save(partner);
        auditService.record(actorUserId, "DRIVER_SUSPEND", "DRIVER", driverId, reason);
        eventPublisher.publishEvent(new DriverSuspendedEvent(saved.getId(), saved.getUserId(), reason, Instant.now()));

        String warning = wasBusy
                ? "Driver was BUSY on an active delivery; order was not automatically modified. Use admin order actions if intervention is needed."
                : null;
        return toResponse(saved, wasBusy, warning);
    }

    @Transactional
    public AdminDriverResponse reinstate(UUID driverId, UUID actorUserId) {
        DeliveryPartner partner = deliveryPartnerRepository.findById(driverId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Driver profile not found"));
        if (partner.getStatus() != DeliveryPartnerStatus.SUSPENDED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only SUSPENDED drivers can be reinstated (current: " + partner.getStatus() + ")"
            );
        }
        partner.setStatus(DeliveryPartnerStatus.OFFLINE);
        partner.setSuspensionReason(null);
        DeliveryPartner saved = deliveryPartnerRepository.save(partner);
        auditService.record(actorUserId, "DRIVER_REINSTATE", "DRIVER", driverId, null);
        return toResponse(saved, false, null);
    }

    private AdminDriverResponse toResponse(DeliveryPartner partner, boolean hasActiveDelivery, String warning) {
        String name = userAccountPort.findFirstNamesByIds(Set.of(partner.getUserId()))
                .getOrDefault(partner.getUserId(), "Driver");
        return AdminDriverResponse.fromEntity(partner, name, hasActiveDelivery, warning);
    }
}
