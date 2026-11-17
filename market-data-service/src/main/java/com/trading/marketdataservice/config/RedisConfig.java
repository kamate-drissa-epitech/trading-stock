package com.trading.marketdataservice.config;

import com.trading.marketdataservice.dto.StockPrice;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class RedisConfig {

    @Bean
    public RedisTemplate<String, StockPrice> stockPriceRedisTemplate(
            RedisConnectionFactory connectionFactory) {

        RedisTemplate<String, StockPrice> template = new RedisTemplate<>();

        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(new StringRedisSerializer());

        var objectMapper = JsonMapper.builder().build();

        var serializer =
                new JacksonJsonRedisSerializer<>(objectMapper, StockPrice.class);

        template.setValueSerializer(serializer);

        template.afterPropertiesSet();

        return template;
    }
}