package com.trading.portfolioservice.service;

import com.trading.portfolioservice.entity.Holding;
import com.trading.portfolioservice.repository.HoldingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class PortfolioEventConsumer {

    private final HoldingRepository holdingRepository;

    @KafkaListener(topics = "order.executed")
    public void consumeOrderExecuted(@Payload Map<String, Object> payload ) {
        try {
            String userId = (String) payload.get("userId");
            String symbol = (String) payload.get("symbol");
            String type = (String) payload.get("orderType");
            int quantity = Integer.parseInt( payload.get("quantity").toString());
            BigDecimal price = new BigDecimal( payload.get("price").toString());

            log.info("Updating portfolio user : {} : {} x {} at {}", userId, symbol, quantity, price);

            if ("BUY".equals(type)) {
                log.info("Order buy executed");
                addHolding(userId, symbol, quantity, price);
            } else if ("SELL".equals(type)) {
                log.info("Order sell executed");
                removeHolding(userId, symbol, quantity);
            }

        }catch (Exception e){
            log.error("Error updating portfolio {}", e.getMessage());
        }
    }

    /**
     * Add or update after buy order
     * Calculate new average by price
     * @param userId
     * @param symbol
     * @param quantity
     * @param price
     */
    private void addHolding(String userId, String symbol, int quantity, BigDecimal price) {
        Holding holding =  holdingRepository
                .findByUserIdAndSymbol(userId, symbol)
                .orElse(null);
        log.info("Adding portfolio holding : {}", holding);
        if (holding == null) {
            // First buying
            holding = new Holding();
            holding.setUserId(userId);
            holding.setSymbol(symbol);
            holding.setQuantity(quantity);
            holding.setCompanyName(symbol);
            holding.setAverageByPrice(price);
            holding.setTotalInvested(price.multiply(BigDecimal.valueOf(quantity)));
        }else   {
            int newQuantity = quantity + holding.getQuantity();
            BigDecimal newInvested = holding.getTotalInvested().add(price.multiply(BigDecimal.valueOf(quantity)));
            BigDecimal newAverageByPrice = newInvested.divide(BigDecimal.valueOf(newQuantity), 2, RoundingMode.HALF_UP);

            holding.setQuantity(newQuantity);
            holding.setTotalInvested(newInvested);
            holding.setAverageByPrice(newAverageByPrice);

        }

        holdingRepository.save(holding);
        log.info("Holding updated for : {}  {} shares of {}", userId, holding.getQuantity(), symbol);
    }

    private void removeHolding(String userId, String symbol, int quantity) {
        Holding holding =  holdingRepository
                .findByUserIdAndSymbol(userId, symbol)
                .orElseThrow(() -> new RuntimeException("Holding not found"));

        if (holding.getQuantity() < quantity) {
            throw new RuntimeException("Insufficient quantity for holding to sell");
        }
        int newQuantity = quantity - holding.getQuantity();

        if (newQuantity == 0) {
            holdingRepository.delete(holding);
            log.info("Holding deleted for : {}  {}", userId, symbol);
        }else {
            BigDecimal newInvested = holding.getAverageByPrice()
                    .multiply(BigDecimal.valueOf(newQuantity));
            holding.setQuantity(newQuantity);
            holding.setTotalInvested(newInvested);
            holdingRepository.save(holding);
            log.info("Holding reduced for : {} now has   {} shares of  {}", userId, newQuantity, symbol);
        }
    }

}
