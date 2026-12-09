package dev.shubhrajit.orderservice;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * What the API returns for an order. Decouples the JSON contract from the
 * entity and the table:
 * an entity change no longer changes the API by accident.
 */
public record OrderResponse(
    Long id, OrderStatus status, BigDecimal totalAmount, Instant createdAt) {

  /** The single place where an entity becomes API output. */
  public static OrderResponse from(Order order) {
    return new OrderResponse(
        order.getId(), order.getStatus(), order.getTotalAmount(), order.getCreatedAt());
  }
}
