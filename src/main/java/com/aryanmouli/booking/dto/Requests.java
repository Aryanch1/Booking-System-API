package com.aryanmouli.booking.dto;

import com.aryanmouli.booking.model.ResourceType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Inbound request bodies, validated with Bean Validation at the controller edge. */
public final class Requests {

    private Requests() {
    }

    public record CreateResourceRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull ResourceType type,
            @Size(max = 500) String description,
            @Min(1) @Max(10000) int capacity,
            @NotNull @DecimalMin(value = "0.00", inclusive = true) BigDecimal hourlyRate) {
    }

    public record UpdateResourceRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull ResourceType type,
            @Size(max = 500) String description,
            @Min(1) @Max(10000) int capacity,
            @NotNull @DecimalMin(value = "0.00", inclusive = true) BigDecimal hourlyRate,
            boolean active) {
    }

    public record CreateBookingRequest(
            @NotNull Long resourceId,
            @NotBlank @Size(max = 120) String guestName,
            @NotBlank @Email @Size(max = 160) String guestEmail,
            @Min(1) @Max(10000) int guests,
            @NotNull LocalDateTime startTime,
            @NotNull LocalDateTime endTime,
            @Size(max = 500) String notes) {
    }

    public record RescheduleRequest(
            @NotNull LocalDateTime startTime,
            @NotNull LocalDateTime endTime) {
    }

    public record QuoteRequest(
            @NotNull Long resourceId,
            @NotNull LocalDateTime startTime,
            @NotNull LocalDateTime endTime) {
    }
}
