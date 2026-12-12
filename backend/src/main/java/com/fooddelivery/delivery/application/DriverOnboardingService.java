package com.fooddelivery.delivery.application;

import java.time.Instant;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.common.event.DriverApprovedEvent;

import com.fooddelivery.delivery.api.dto.DriverProfileResponse;
import com.fooddelivery.delivery.api.dto.OnboardDriverRequest;
import com.fooddelivery.delivery.domain.DeliveryPartner;
import com.fooddelivery.delivery.domain.DeliveryPartnerStatus;
import com.fooddelivery.delivery.infrastructure.DeliveryPartnerRepository;
import com.fooddelivery.user.application.UserAccountPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DriverOnboardingService {

    private final DeliveryPartnerRepository deliveryPartnerRepository;
    private final UserAccountPort userAccountPort;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public DriverProfileResponse apply(UUID customerUserId, OnboardDriverRequest request) {
        if (deliveryPartnerRepository.existsByUserId(customerUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "You already have a driver application or profile"
            );
        }

        DeliveryPartner partner = new DeliveryPartner();
        partner.setUserId(customerUserId);
        partner.setVehicleType(request.vehicleType().trim());
        partner.setLicenseNumber(request.licenseNumber().trim());
        partner.setStatus(DeliveryPartnerStatus.PENDING_APPROVAL);

        try {
            DeliveryPartner saved = deliveryPartnerRepository.saveAndFlush(partner);
            return DriverProfileResponse.fromEntity(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "You already have a driver application or profile"
            );
        }
    }

    @Transactional(readOnly = true)
    public DriverProfileResponse getMyApplication(UUID userId) {
        DeliveryPartner partner = deliveryPartnerRepository.findByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No driver application found"));
        return DriverProfileResponse.fromEntity(partner);
    }

    /**
     * Approves a pending driver application, sets profile status to OFFLINE, and promotes the
     * user's role to DRIVER via UserAccountPort atomically (admin HTTP endpoint arrives in Phase 5).
     */
    @Transactional
    public DriverProfileResponse approveDriver(UUID deliveryPartnerId) {
        DeliveryPartner partner = deliveryPartnerRepository.findById(deliveryPartnerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Driver profile not found"));
        if (partner.getStatus() != DeliveryPartnerStatus.PENDING_APPROVAL) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Driver is not pending approval (current status: " + partner.getStatus() + ")"
            );
        }
        partner.setStatus(DeliveryPartnerStatus.OFFLINE);
        DeliveryPartner saved = deliveryPartnerRepository.save(partner);
        userAccountPort.promoteToDriver(saved.getUserId());
        eventPublisher.publishEvent(new DriverApprovedEvent(saved.getId(), saved.getUserId(), Instant.now()));
        return DriverProfileResponse.fromEntity(saved);
    }
}
