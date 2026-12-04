package dev.shubhrajit.orderservice;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OrderController {

  private final OrderRepository orderRepository;

  public OrderController(OrderRepository repository) {

    this.orderRepository = repository;

  }

  @GetMapping("/orders")
  public List<Order> getAllOrders() {

    return orderRepository.findAll();

  }

}
