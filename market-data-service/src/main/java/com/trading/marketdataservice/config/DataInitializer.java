package com.trading.marketdataservice.config;

import com.trading.marketdataservice.entity.Stock;
import com.trading.marketdataservice.repository.StockRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

@Component
@Slf4j
@RequiredArgsConstructor
@Order(value = 1)
public class DataInitializer implements CommandLineRunner {
    private final StockRepository stockRepository;

    @Override
    public void run(String... args) throws Exception {

        if (stockRepository.count() > 0) {
            log.info("Stock Data Service has been initialized - Skipping");
            return;
        }

        log.info("Initializing Stock Data Service");

        List<Stock> stocks = List.of(
                new Stock("AAPL",
                        "Apple Inc",
                        BigDecimal.valueOf(189.5),
                        "NASDAQ",
                        "USD", true),
                new Stock("GOOGL",
                        "Alphabet",
                        BigDecimal.valueOf(100),
                        "NASDAQ",
                        "USD", true),
                new Stock("MSD",
                        "Microsoft Corporation",
                        BigDecimal.valueOf(200.3),
                        "NASDAQ",
                        "USD", true),

                // Ivorian stocks
                new Stock("ORG",
                        "Orange",
                        BigDecimal.valueOf(153.4),
                        "OR",
                        "XOF", true),
                new Stock("MTN",
                        "MTN Inc",
                        BigDecimal.valueOf(300.5),
                        "NASDAQ",
                        "XOF", true)
        );

        stockRepository.saveAll(stocks);
        log.info("Stock Data Service has been initialized - Done {}", stocks.size());


    }
}
