package com.trading.marketdataservice.dto;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockPrice {

    private String symbol;

    private String companyName;

    private BigDecimal price;

    private BigDecimal change; // NSE, NASDAQ

    private BigDecimal changePercent;

    private BigDecimal high; // XOF, USD

    private BigDecimal low;

    private BigDecimal open;

    private long volume;

    private LocalDateTime timestamp;

}
