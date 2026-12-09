package dev.shubhrajit.orderservice;

/**
 * An order was asked to move to a status its lifecycle doesn't allow (e.g. cancel a CONFIRMED
 * order). The global exception handler maps it to 409 Conflict.
 *
 * <p>A dedicated type instead of IllegalStateException: mapping every IllegalStateException to 409
 * would also turn unrelated bugs (from Spring, Hibernate, our own code) into a misleading 409.
 */
public class InvalidOrderStateException extends RuntimeException {

  public InvalidOrderStateException(Long orderId, OrderStatus from, OrderStatus to) {
    super("Order " + orderId + " cannot move from " + from + " to " + to);
  }
}
