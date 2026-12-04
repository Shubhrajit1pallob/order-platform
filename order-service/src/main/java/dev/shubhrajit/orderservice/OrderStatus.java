package dev.shubhrajit.orderservice;

public enum OrderStatus {
  PLACED("Order placed, stock reserved", false),
  CONFIRMED("Stock reservation confirmed", true),
  REJECTED("Not enough stock or Inventory unavailable", true),
  CANCELLED("Order was voided", true);

  private final String desc;
  private final boolean isTerminal;

  OrderStatus(String desc, boolean isTerminal) {
    this.desc = desc;
    this.isTerminal = isTerminal;
  }

  public String getDescription() {
    return desc;
  }

  public boolean isTerminal() {
    return isTerminal;
  }
}
