package dev.shubhrajit.orderservice;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/**
 * Body of POST /orders: the only fields a client is allowed to set.
 *
 * <p>id, status and createdAt are deliberately absent: the database generates id and createdAt,
 * and the service sets status to PLACED. The constraints only run when the controller parameter
 * is annotated {@code @Valid}.
 *
 * <p>Day 5 replaces totalAmount with order items; the server will compute the total.
 */
public record CreateOrderRequest(
    @NotNull
    @Positive
    @Digits(integer = 10, fraction = 2) // matches NUMERIC(12, 2): 10 digits before the point, 2 after
    BigDecimal totalAmount) {}
