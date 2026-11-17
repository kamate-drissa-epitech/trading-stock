package com.trading.marketdataservice.service;

import com.trading.marketdataservice.dto.StockPrice;
import com.trading.marketdataservice.entity.Stock;
import com.trading.marketdataservice.repository.StockRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import tools.jackson.databind.ObjectMapper;
@Service
@Slf4j
@RequiredArgsConstructor
@Order(value = 2)
public class MarketDataService implements CommandLineRunner {

    private final StockRepository stockRepository;

    // ConcurrentHashMap for threads safety
    private final Map<String, StockPrice> stockPrices = new ConcurrentHashMap<>();
    private final Random random = new Random();
    private final RedisTemplate<String, StockPrice> redisTemplate;
    private static final String PRICE_KEY_PREFIX = "stock:price:";
    private final SimpMessagingTemplate simpMessagingTemplate;
    private static final String PRICE_UPDATED_TOPIC = "stock.price.updated";
    private final KafkaTemplate<String, Object> kafkaTemplate;
    /**
     * Initialize Stock prices
     * @PostConstruct - runs when context is ready
     */
    @Override
    public void run(String... args) throws Exception {
        log.info("Initializing stock prices...");

        List<Stock> stocks = stockRepository.findByActiveTrue();

        if (stocks.isEmpty()) {
            log.warn("Actives stocks not found!");
        }

        stocks.forEach(stock -> {
            StockPrice stockPrice = new StockPrice();
            stockPrice.setSymbol(stock.getSymbol());
            stockPrice.setCompanyName(stock.getCompanyName());
            stockPrice.setPrice(stock.getInitialPrice());
            stockPrice.setHigh(stock.getInitialPrice());
            stockPrice.setLow(stock.getInitialPrice());
            stockPrice.setChange(BigDecimal.ZERO);
            stockPrice.setChangePercent(BigDecimal.ZERO);
            stockPrice.setOpen(BigDecimal.ONE);
            stockPrice.setVolume(0L);
            stockPrice.setTimestamp(LocalDateTime.now());

            stockPrices.put(stock.getSymbol(), stockPrice);

            log.info("Loaded  stock {} at {} .", stock.getSymbol(), stock.getInitialPrice());

        });

        log.info("Initialized {} stock .", stocks.size());
    }


    /**
     * Scheduled price update - every 2 seconds
     */
    @Scheduled(fixedRateString = "${market.price-update-interval}")
    public void updateStockPrice() {

        if (stockPrices.isEmpty()) {
            log.warn("No stock prices found!");
            return;
        }

        stockPrices.forEach((stockSymbol, currentPrice) -> {
            BigDecimal oldPrice = currentPrice.getPrice();

            // +- 0.5
            double priceMovement = (random.nextDouble() - 0.5) * 0.5;

            BigDecimal priceChange = oldPrice.multiply(BigDecimal.valueOf(priceMovement / 100))
                    .setScale(2, RoundingMode.HALF_UP);

            BigDecimal newPrice = oldPrice.add(priceChange).setScale(2, RoundingMode.HALF_UP);

            // Prevent negative price
            if (newPrice.compareTo(BigDecimal.valueOf(1)) < 0) {
                newPrice = BigDecimal.valueOf(1);
            }

            BigDecimal changeAmount = newPrice.subtract(currentPrice.getOpen()).setScale(2, RoundingMode.HALF_UP);

            BigDecimal changePercent = changeAmount
                    .divide(currentPrice.getOpen(), 4, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100))
                    .setScale(2, RoundingMode.HALF_UP);

            // Update high - Low
            BigDecimal newHigh = newPrice.compareTo(currentPrice.getHigh()) > 0 ? newPrice : currentPrice.getHigh();
            BigDecimal newLow = newPrice.compareTo(currentPrice.getLow()) < 0 ? newPrice : currentPrice.getLow();

            currentPrice.setPrice(newPrice);
            currentPrice.setChange(changeAmount);
            currentPrice.setChangePercent(changePercent);
            currentPrice.setHigh(newHigh);
            currentPrice.setLow(newLow);

            // 1 . Cache in redis
            redisTemplate.opsForValue().set(PRICE_KEY_PREFIX + stockSymbol, currentPrice);

            //2. Broadcast via websocket to the clients
            simpMessagingTemplate.convertAndSend("/topic/prices" + stockSymbol, currentPrice);

            //3. Publish to kafka
            Map<String, Object> priceUpdateEvent = new HashMap<>();
            priceUpdateEvent.put("price", currentPrice.getPrice());
            priceUpdateEvent.put("symbol", stockSymbol);
            priceUpdateEvent.put("time", LocalDateTime.now().toString());
            kafkaTemplate.send(PRICE_UPDATED_TOPIC, stockSymbol, priceUpdateEvent);

        });
        log.debug("Prices updated for {} stocks", stockPrices.size() );
    }


    /**
     * Get current price from redis
     * @param symbol
     * @return
     */
    public StockPrice  getPrice(String symbol) {
        StockPrice cached =  redisTemplate.opsForValue().get(PRICE_KEY_PREFIX + symbol);

        if (cached != null) {
            log.info("Redis returned type: {}", cached.getClass().getName());
            return cached;
        }

        // Fallback
        StockPrice price = stockPrices.get(symbol.toUpperCase());

        if (price == null) {
            throw new RuntimeException("Stock not found!");
        }
        return price;
    }

    /**
     * Get all active stock prices
     * @return
     */
    public List<StockPrice> getAllPrices() {
        return stockPrices.values().stream().toList();
    }

    public List<Stock> getAllStocks() {
        return stockRepository.findByActiveTrue();
    }




}
