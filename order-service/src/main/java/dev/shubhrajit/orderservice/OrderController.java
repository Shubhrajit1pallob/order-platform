package dev.shubhrajit.orderservice;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * HTTP only: paths, status codes, request validation. Every decision is
 * delegated to OrderService,
 * and errors are turned into responses by the global exception handler, so
 * there's no try/catch here.
 */
@RestController
@RequestMapping("/orders")
public class OrderController {

  private final OrderService orderService;

  public OrderController(OrderService orderService) {
    this.orderService = orderService;
  }

  @GetMapping
  public List<OrderResponse> getAll() {
    return orderService.findAll();
  }

  @GetMapping("/{id}")
  public OrderResponse getById(@PathVariable Long id) {
    return orderService.findById(id);
  }

  /**
   * 201 Created + Location header pointing at the new order (REST convention for
   * POST).
   */
  @PostMapping
  public ResponseEntity<OrderResponse> create(@Valid @RequestBody CreateOrderRequest request) {
    OrderResponse created = orderService.create(request);
    URI location = ServletUriComponentsBuilder.fromCurrentRequest()
        .path("/{id}")
        .buildAndExpand(created.id())
        .toUri();
    return ResponseEntity.created(location).body(created);
  }

  /**
   * An action, not a field update: orders are cancelled, never edited or deleted.
   */
  @PostMapping("/{id}/cancel")
  public OrderResponse cancel(@PathVariable Long id) {
    return orderService.cancel(id);
  }
}
