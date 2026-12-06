package com.aditya2254.ecommerceapp.userservice.service;

import com.aditya2254.ecommerceapp.userservice.dto.CachedUser;
import com.aditya2254.ecommerceapp.userservice.entity.User;
import com.aditya2254.ecommerceapp.userservice.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Service class for handling user-related operations.
 * 
 * This service implements Spring Security's UserDetailsService interface, which is
 * used by Spring Security during the authentication process to load user details.
 * 
 * The class also provides methods for retrieving user profile information.
 * 
 * The @Service annotation marks this class as a Spring service component, making it
 * eligible for dependency injection.
 * 
 * The @RequiredArgsConstructor is a Lombok annotation that generates a constructor
 * with required arguments for all final fields, which enables constructor-based
 * dependency injection.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserService implements UserDetailsService {

    /**
     * Repository for accessing user data in the database.
     */
    private final UserRepository userRepository;
    private final UserCacheService userCacheService;

    /**
     * Loads a user by their username.
     * 
     * This method is required by the UserDetailsService interface and is used by
     * Spring Security during the authentication process. It retrieves a user from
     * the database based on their username.
     * 
     * The User entity implements UserDetails, so it can be returned directly.
     * 
     * @param username the username to search for
     * @return the UserDetails object containing the user's information
     * @throws UsernameNotFoundException if the user is not found
     */
    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {

        // Create UserPrincipal (without password)
        Optional<CachedUser> cachedUser = userCacheService.getCachedUserPrincipal(username);

        if (cachedUser.isPresent()) {
            log.debug("Returning cached user for username: {}", username);
            CachedUser cached = cachedUser.get();
            return User.builder()
                    .id(cached.getId())
                    .username(cached.getUsername())
                    .password(cached.getPassword())
                    .email(cached.getEmail())
                    .role(cached.getRole())
                    .build();
        }
        log.debug("Cache miss - fetching user profile from database for userName: {}", username);
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));

        // Cache the user profile
        userCacheService.cacheUserPrincipal(username, user);

        return user;
    }

    /**
     * Retrieves the user profile for a given user ID.
     *
     * This method first checks the cache for the user profile. If found, it returns
     * the cached profile. If not found in the cache, it fetches the user from the
     * database and caches the profile for future requests.
     *
     * @param userId the ID of the user whose profile is to be retrieved
     * @return the User entity containing the user's profile information
     */
    public User loadUserById(Long userId) {
        // Try cache first
        Optional<CachedUser> cachedUser = userCacheService.getCachedUser(userId);
        if (cachedUser.isPresent()) {
            log.debug("Returning cached user profile for userId: {}", userId);
            CachedUser cached = cachedUser.get();

            // Convert CachedUser back to User entity
            return User.builder()
                    .id(cached.getId())
                    .username(cached.getUsername())
                    .email(cached.getEmail())
                    .role(cached.getRole())
                    .build();
        }

        // Cache miss - fetch from database
        log.debug("Cache miss - fetching user profile from database for userId: {}", userId);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found with id: " + userId));

        // Cache the user profile
        userCacheService.cacheUser(userId, user);

        return user;
    }


    public User updateUser(User user) {
        User updatedUser = userRepository.save(user);

        // Invalidate cache after update
        userCacheService.invalidateUser(user.getId(), user.getUsername());

        return updatedUser;
    }


}
