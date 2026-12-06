package com.aditya2254.ecommerceapp.userservice.service;

import com.aditya2254.ecommerceapp.userservice.dto.CachedUser;
import com.aditya2254.ecommerceapp.userservice.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.core.userdetails.UserCache;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserCacheService {

    private final RedisTemplate<String, Object> redisTemplate;

    @Value("${user.cache.ttl:1800}") // Default 30 minutes
    private long cacheTtlSeconds;

    private static final String USER_CACHE_PREFIX = "user:";
    private static final String USER_PRINCIPAL_CACHE_PREFIX = "user_principal:";

    /**
     * Cache user principal for authentication
     */
    public void cacheUserPrincipal(String username, User user) {
        try {
            String key = USER_CACHE_PREFIX + username;
            // Create a copy without password for caching
            CachedUser cacheableUser = CachedUser.builder()
                    .id(user.getId())
                    .username(user.getUsername())
                    .password(user.getPassword())
                    .email(user.getEmail())
                    .role(user.getRole())
                    .build();
            redisTemplate.opsForValue().set(key, cacheableUser, Duration.ofSeconds(cacheTtlSeconds));
            log.debug("Cached user profile for userId: {}", username);
        } catch (Exception e) {
            log.error("Error caching user for userId: {}", username, e);
        }
    }

    /**
     * Get cached user principal
     */
    public Optional<CachedUser> getCachedUserPrincipal(String username) {
        try {
            String key = USER_CACHE_PREFIX + username;
            Object cached = redisTemplate.opsForValue().get(key);
            if (cached instanceof CachedUser cachedUser) {
                log.debug("Cache hit for user principal: {}", username);
                return Optional.of(cachedUser);
            }
            log.debug("Cache miss for user principal: {}", username);
            return Optional.empty();
        } catch (Exception e) {
            log.error("Error retrieving cached user principal for username: {}", username, e);
            // Clear corrupted cache entry
            try {
                redisTemplate.delete(USER_PRINCIPAL_CACHE_PREFIX + username);
            } catch (Exception deleteError) {
                log.warn("Failed to delete corrupted cache entry for: {}", username);
            }
            return Optional.empty();
        }
    }


    /**
     * Cache full user profile for profile endpoints
     */
    public void cacheUser(Long userId, User user) {
        try {
            String key = USER_CACHE_PREFIX + userId;
            // Create a copy without password for caching
            CachedUser cacheableUser = CachedUser.builder()
                    .id(user.getId())
                    .username(user.getUsername())
                    .email(user.getEmail())
                    .role(user.getRole())
                    .build();

            redisTemplate.opsForValue().set(key, cacheableUser, Duration.ofSeconds(cacheTtlSeconds));
            log.debug("Cached user profile for userId: {}", userId);
        } catch (Exception e) {
            log.error("Error caching user for userId: {}", userId, e);
        }
    }

    /**
     * Get cached user profile
     */
    public Optional<CachedUser> getCachedUser(Long userId) {
        try {
            String key = USER_CACHE_PREFIX + userId;
            Object cached = redisTemplate.opsForValue().get(key);
            if (cached instanceof CachedUser cachedUser) {
                log.debug("Cache hit for user profile: {}", userId);
                return Optional.of(cachedUser);
            }
            log.debug("Cache miss for user profile: {}", userId);
            return Optional.empty();
        } catch (Exception e) {
            log.error("Error retrieving cached user for userId: {}", userId, e);
            // Clear corrupted cache entry
            try {
                redisTemplate.delete(USER_CACHE_PREFIX + userId);
            } catch (Exception deleteError) {
                log.warn("Failed to delete corrupted cache entry for userId: {}", userId);
            }
            return Optional.empty();
        }
    }


    /**
     * Invalidate user cache (useful for updates)
     */
    public void invalidateUser(Long userId, String username) {
        try {
            redisTemplate.delete(USER_CACHE_PREFIX + userId);
            redisTemplate.delete(USER_PRINCIPAL_CACHE_PREFIX + username);
            log.debug("Invalidated cache for userId: {} and username: {}", userId, username);
        } catch (Exception e) {
            log.error("Error invalidating cache for userId: {} and username: {}", userId, username, e);
        }
    }
}
