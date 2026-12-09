package dev.shubhrajit.orderservice;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.Generated;
import java.time.Instant;

@Entity
@Table(name = "orders")
public class Order {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private OrderStatus status;

  @Column(nullable = false, precision = 12, scale = 2)
  private BigDecimal totalAmount;

  // Set by the database (DEFAULT now()); Hibernate never writes it.
  // @Generated: read the value back after INSERT (Postgres: INSERT ... RETURNING), otherwise a
  // freshly saved order has createdAt == null until it's loaded again.
  @Generated
  @Column(insertable = false, updatable = false)
  private Instant createdAt;

  // Required by JPA: Hibernate creates the object, then fills the fields from the row.
  protected Order() {}

  public Order(OrderStatus status, BigDecimal totalAmount) {
    this.status = status;
    this.totalAmount = totalAmount;
  }

  /** Cancel a PLACED order. Throws if the order is already in a terminal state. */
  public void cancel() {
    transitionTo(OrderStatus.CANCELLED);
  }

  // The only way status changes after creation: no setter, so every change goes through the rule.
  private void transitionTo(OrderStatus next) {
    if (!status.canTransitionTo(next)) {
      throw new InvalidOrderStateException(id, status, next);
    }
    this.status = next;
  }

  public Long getId() {
    return id;
  }

  public OrderStatus getStatus() {
    return status;
  }

  public BigDecimal getTotalAmount() {
    return totalAmount;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
