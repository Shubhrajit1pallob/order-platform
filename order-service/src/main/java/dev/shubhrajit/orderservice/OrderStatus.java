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

  /**
   * The order lifecycle in one place: PLACED → CONFIRMED | REJECTED | CANCELLED; nothing leaves a
   * terminal state. The switch is exhaustive, so adding a constant without deciding its transitions
   * is a compile error.
   */
  public boolean canTransitionTo(OrderStatus next) {
    return switch (this) {
      case PLACED -> next == CONFIRMED || next == REJECTED || next == CANCELLED;
      case CONFIRMED, REJECTED, CANCELLED -> false;
    };
  }
}
