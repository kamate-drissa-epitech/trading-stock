package com.trading.orderservice.service;

import com.trading.orderservice.client.MarketDateClient;
import com.trading.orderservice.client.UserServiceClient;
import com.trading.orderservice.dto.OrderRequest;
import com.trading.orderservice.entity.Order;
import com.trading.orderservice.entity.OrderStatus;
import com.trading.orderservice.entity.OrderType;
import com.trading.orderservice.repository.OrderRepository;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final MarketDateClient marketDateClient;
    private final UserServiceClient userServiceClient;

    private static final String ORDER_EXECUTED_TOPIC = "order.executed";
    private static final String ORDER_FAILED_TOPIC = "order.failed";
    private final KafkaTemplate<String, Object> kafkaTemplate;

    /**
     * Place a BUY or SELL order
     * 1. Get current price from market
     * 2. Calculate the total amount
     * 3. Execute
     * 4. Publish order to Kafka
     */
    public Order placeOrder(OrderRequest request){
          log.info("Placing order {} for user {}", request.getOrderType(), request.getUserId());

        Map<String,Object> priceData = marketDateClient.getStockPrice(request.getSymbol());

        BigDecimal currentPrice = new BigDecimal(priceData.get("price").toString());

        BigDecimal totalAmount = currentPrice.multiply(
                BigDecimal.valueOf(request.getQuantity())
        );

        // Create Order
        Order order = new Order();
        order.setUserId(request.getUserId());
        order.setSymbol(request.getSymbol());
        order.setOrderType(request.getOrderType());
        order.setOrderStatus(OrderStatus.EXECUTED);
        order.setPrice(currentPrice);
        order.setQuantity(request.getQuantity());
        order.setTotalAmount(totalAmount);
        Order savedOrder = orderRepository.save(order);
        log.info("Order created successfully {}", order.getId());

        try{
            if (request.getOrderType() == OrderType.BUY){
                userServiceClient.deductFunds(request.getUserId(), totalAmount);
            }else {
                userServiceClient.creditFunds(request.getUserId(), totalAmount);
            }
            savedOrder.setOrderStatus(OrderStatus.EXECUTED);
            savedOrder.setExecutedAt(LocalDateTime.now());
            orderRepository.save(savedOrder);
            log.info("Order executed {} at {} ", savedOrder.getId(), savedOrder.getExecutedAt());

            publishOrderEvent(ORDER_EXECUTED_TOPIC, savedOrder, null);

        } catch (Exception e) {
            savedOrder.setOrderStatus(OrderStatus.FAILED);
            savedOrder.setFailureReason(e.getMessage());
            savedOrder.setExecutedAt(LocalDateTime.now());
            orderRepository.save(savedOrder);

            log.info("Order failed {} at {} ", savedOrder.getId(), savedOrder.getExecutedAt());
            publishOrderEvent(ORDER_FAILED_TOPIC, savedOrder, e.getMessage());
        }

        return savedOrder;

    }

    public Order getOrder(String orderId){
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Order not found"));


    }

    public List<Order> getMyOrders(String userId){
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }


    private void publishOrderEvent(String topic, Order savedOrder, String reason) {
        Map<String, Object> orderEvent = new HashMap<>();
        orderEvent.put("userId", savedOrder.getUserId());
        orderEvent.put("symbol", savedOrder.getSymbol());
        orderEvent.put("orderType", savedOrder.getOrderType());
        orderEvent.put("price", savedOrder.getPrice());
        orderEvent.put("quantity", savedOrder.getQuantity());
        orderEvent.put("status", savedOrder.getOrderStatus());
        orderEvent.put("totalAmount", savedOrder.getTotalAmount());

        if (reason != null) {
            orderEvent.put("failureReason", reason);
        }

        kafkaTemplate.send(topic, savedOrder.getId(), orderEvent);
        log.info("Event pushed  {} for order {}",  savedOrder.getId(), savedOrder.getOrderStatus());
    }



}
