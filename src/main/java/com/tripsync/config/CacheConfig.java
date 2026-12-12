package com.tripsync.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Configuration;

/**
 * Enables Spring caching (Redis by default, see spring.cache.type).
 * If Redis is unreachable, cache errors are logged and the request falls back to the database
 * instead of failing with a 500.
 */
@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {
    /** Per-trip member balances. Evicted whenever expenses, settlements or members change. */
    public static final String TRIP_BALANCES = "tripBalances";

    private static final Logger log = LoggerFactory.getLogger(CacheConfig.class);

    @Override
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
                log.warn("Cache read failed for {}::{} ({}); using the database", cache.getName(), key, exception.getMessage());
            }

            @Override
            public void handleCachePutError(RuntimeException exception, Cache cache, Object key, Object value) {
                log.warn("Cache write failed for {}::{} ({})", cache.getName(), key, exception.getMessage());
            }

            @Override
            public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
                log.warn("Cache evict failed for {}::{} ({})", cache.getName(), key, exception.getMessage());
            }

            @Override
            public void handleCacheClearError(RuntimeException exception, Cache cache) {
                log.warn("Cache clear failed for {} ({})", cache.getName(), exception.getMessage());
            }
        };
    }
}
