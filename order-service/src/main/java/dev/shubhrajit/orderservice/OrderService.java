package dev.shubhrajit.orderservice;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases for orders. Owns the transaction boundary; the business rules themselves live in
 * Order / OrderStatus. Returns DTOs, so entities never leave the transaction (no lazy-loading
 * surprises in the controller with open-in-view off).
 */
@Service
@Transactional(readOnly = true) // default for every method; writes override it below
public class OrderService {

  private final OrderRepository orderRepository;

  public OrderService(OrderRepository orderRepository) {
    this.orderRepository = orderRepository;
  }

  public List<OrderResponse> findAll() {
    return orderRepository.findAll().stream().map(OrderResponse::from).toList();
  }

  public OrderResponse findById(Long id) {
    return OrderResponse.from(getOrder(id));
  }

  @Transactional
  public OrderResponse create(CreateOrderRequest request) {
    // Status is decided here, never by the client.
    Order order = new Order(OrderStatus.PLACED, request.totalAmount());
    return OrderResponse.from(orderRepository.save(order));
  }

  @Transactional
  public OrderResponse cancel(Long id) {
    Order order = getOrder(id);
    order.cancel();
    // No save(): the order is managed by this transaction, so Hibernate sees the changed
    // status (dirty checking) and issues the UPDATE when the transaction commits.
    return OrderResponse.from(order);
  }

  private Order getOrder(Long id) {
    return orderRepository.findById(id).orElseThrow(() -> new OrderNotFoundException(id));
  }
}
