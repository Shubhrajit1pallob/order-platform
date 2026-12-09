package dev.shubhrajit.orderservice;

/** No order with this id. The global exception handler maps it to 404 Not Found. */
public class OrderNotFoundException extends RuntimeException {

  public OrderNotFoundException(Long orderId) {
    super("Order " + orderId + " not found");
  }
}
