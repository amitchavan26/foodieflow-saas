package com.fooddelivery.restaurant.application;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fooddelivery.restaurant.api.dto.OpeningHourDto;
import com.fooddelivery.restaurant.domain.RestaurantOpeningHour;
import com.fooddelivery.restaurant.infrastructure.RestaurantOpeningHourRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OpeningHoursService {

    private final RestaurantOpeningHourRepository openingHourRepository;

    @Transactional(readOnly = true)
    public List<OpeningHourDto> listForRestaurant(UUID restaurantId) {
        return openingHourRepository.findByRestaurantIdOrderByDayOfWeekAsc(restaurantId).stream()
                .map(OpeningHourDto::fromEntity)
                .toList();
    }

    @Transactional
    public List<OpeningHourDto> replaceForRestaurant(UUID restaurantId, List<OpeningHourDto> hours) {
        if (hours == null) {
            return listForRestaurant(restaurantId);
        }
        Set<Integer> seenDays = new HashSet<>();
        for (OpeningHourDto dto : hours) {
            if (!seenDays.add(dto.dayOfWeek())) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Duplicate dayOfWeek in openingHours: " + dto.dayOfWeek()
                );
            }
            if (!dto.closed()) {
                if (dto.openTime() == null || dto.openTime().isBlank()
                        || dto.closeTime() == null || dto.closeTime().isBlank()) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "openTime and closeTime are required when closed is false"
                    );
                }
                if (dto.openTime().compareTo(dto.closeTime()) >= 0) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "openTime must be before closeTime for day " + dto.dayOfWeek()
                    );
                }
            }
        }

        openingHourRepository.deleteByRestaurantId(restaurantId);
        openingHourRepository.flush();

        List<RestaurantOpeningHour> entities = hours.stream().map(dto -> {
            RestaurantOpeningHour row = new RestaurantOpeningHour();
            row.setRestaurantId(restaurantId);
            row.setDayOfWeek(dto.dayOfWeek().shortValue());
            row.setClosed(dto.closed());
            row.setOpenTime(dto.closed() ? null : dto.openTime());
            row.setCloseTime(dto.closed() ? null : dto.closeTime());
            return row;
        }).toList();

        return openingHourRepository.saveAll(entities).stream()
                .sorted((a, b) -> Short.compare(a.getDayOfWeek(), b.getDayOfWeek()))
                .map(OpeningHourDto::fromEntity)
                .toList();
    }
}
