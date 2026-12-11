package com.drivehub.catalog;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class FilterCache {
    static final String KEY="drivehub:catalog:options:v1";
    private final CatalogRepository cars;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    FilterCache(CatalogRepository cars,StringRedisTemplate redis,ObjectMapper json) {
        this.cars=cars; this.redis=redis; this.json=json;
    }

    CatalogModels.Filters get() {
        try {
            String cached=redis.opsForValue().get(KEY);
            if (cached!=null) return json.readValue(cached,CatalogModels.Filters.class);
        } catch (DataAccessException | JsonProcessingException ignored) {
            // A cache failure leaves MySQL available as the source of truth.
        }
        var options=cars.filters();
        try { redis.opsForValue().set(KEY,json.writeValueAsString(options),Duration.ofSeconds(60)); }
        catch (DataAccessException | JsonProcessingException ignored) { }
        return options;
    }

    @TransactionalEventListener
    void invalidate(CatalogService.Changed event) {
        try { redis.delete(KEY); } catch (DataAccessException ignored) { }
    }
}
