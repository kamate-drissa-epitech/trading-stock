package com.trading.userservice.service;

import com.trading.userservice.dto.AuthResponse;
import com.trading.userservice.dto.LoginRequest;
import com.trading.userservice.dto.RegisterRequest;
import com.trading.userservice.dto.UserResponse;
import com.trading.userservice.entity.User;
import com.trading.userservice.repository.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.security.Key;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final KafkaTemplate <String, Object> kafkaTemplate;

    private static final String USER_REGISTER_TOPIC = "user.registered";
    private static final String USER_LOGIN_TOPIC = "user.login";

    @Value("${jwt.expiration}")
    private  long jwtExpiration;

    @Value("${jwt.secret}")
    private String secretKey;

    @Value("${jwt.refresh-expiration}")
    private long refreshExpiration;

    public AuthResponse register(RegisterRequest request) {

        log.info("Register request {}", request);

        if (userRepository.existsByEmail(request.getEmail())) {
            throw new RuntimeException("Email already in use " + request.getEmail());
        }

        User user = new User();
        user.setEmail(request.getEmail());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setFirstName(request.getFirstName());
        user.setLastName(request.getLastName());
        user.setWalletBalance(
                request.getInitialDeposit() != null
                ? request.getInitialDeposit()
                : BigDecimal.valueOf(10000)
        );
        User savedUser = userRepository.save(user);
        log.info("Saved user {}", savedUser.getId());

        // Publish user.register event to kafka
        Map<String, Object> userRegisterEvent = new HashMap<>();
        userRegisterEvent.put("userId", savedUser.getId());
        userRegisterEvent.put("email", savedUser.getEmail());
        userRegisterEvent.put("firstname", savedUser.getFirstName());
        userRegisterEvent.put("lastname", savedUser.getLastName());
        userRegisterEvent.put("walletBalance", savedUser.getWalletBalance());

        kafkaTemplate.send(USER_REGISTER_TOPIC, savedUser.getId(), userRegisterEvent);

        String token = generateAccessToken(savedUser.getId(), savedUser.getEmail());
        String refreshToken = generateRefreshToken(savedUser.getId());

        return buildAuthResponse(savedUser, token, refreshToken);

    }

    public AuthResponse login(LoginRequest request) {
        log.info("Login request {}", request.getEmail());

        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new RuntimeException("User not found"));

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new RuntimeException("Invalid password");
        }

        String token = generateAccessToken(user.getId(), user.getEmail());
        String refreshToken = generateRefreshToken(user.getId());

        return buildAuthResponse(user, token, refreshToken);

    }

    public UserResponse getUserById(String userId) {
        User user =  userRepository.findById(userId).orElseThrow(() -> new RuntimeException("User not found" + userId));

        return mapToResponse(user);

    }

    /**
     * Add funds to wallet
     * @param userId
     * @param amount
     * @return
     */
    public UserResponse addFunds(String userId, BigDecimal amount) {
        User user =  userRepository.findById(userId).orElseThrow(() -> new RuntimeException("User not found" + userId));

        user.setWalletBalance(user.getWalletBalance().add(amount));
        User savedUser = userRepository.save(user);

        log.info("Fund {} add to user {}", amount, savedUser.getId());
        return mapToResponse(savedUser);
    }

    /**
     * Deduct fund from wallet and call on buy
     * @param userId
     * @param amount
     * @return
     */

    public UserResponse deductFunds(String userId, BigDecimal amount) {
        User user =  userRepository.findById(userId).orElseThrow(() -> new RuntimeException("User not found" + userId));

        if (user.getWalletBalance().compareTo(amount) < 0) {
            throw new RuntimeException("Not enough funds");
        }else {
            user.setWalletBalance(user.getWalletBalance().subtract(amount));
        }
        User savedUser = userRepository.save(user);
        log.info("Fund {} deducted from user {}", amount, savedUser.getId());
        return mapToResponse(savedUser);
    }

    /**
     * Credit funds to wallet and call on sale order
     * @param userId
     * @param amount
     * @return
     */

    public UserResponse credit(String userId, BigDecimal amount) {
        User user =  userRepository.findById(userId).orElseThrow(() -> new RuntimeException("User not found" + userId));

        user.setWalletBalance(user.getWalletBalance().add(amount));
        User savedUser = userRepository.save(user);
        log.info("Credit {} credited to user {}", amount, savedUser.getId());
        return mapToResponse(savedUser);
    }

    private  String generateAccessToken(String userId, String email) {
            return Jwts.builder()
                    .claim("userId", userId)
                    .subject(email)
                    .issuedAt(new Date())
                    .expiration(new Date(System.currentTimeMillis() + jwtExpiration))
                    .signWith(getSigninKey())
                    .compact();
    }

    private  String generateRefreshToken(String userId) {
        return Jwts.builder()
                .claim("userId", userId)
                .subject(userId)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + refreshExpiration))
                .signWith(getSigninKey())
                .compact();
    }

    private AuthResponse buildAuthResponse(User user, String token, String refreshToken) {
        AuthResponse response = new AuthResponse();
        response.setAccessToken(token);
        response.setRefreshToken(refreshToken);
        response.setUserId(user.getId());
        response.setEmail(user.getEmail());
        response.setFirstName(user.getFirstName());
        response.setLastName(user.getLastName());
        response.setWalletBalance(user.getWalletBalance());
        return response;
    }

    private Key getSigninKey() {
        byte[] keyBytes = Decoders.BASE64.decode(secretKey);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    private UserResponse mapToResponse(User user) {
        UserResponse userResponse = new UserResponse();
        userResponse.setId(user.getId());
        userResponse.setEmail(user.getEmail());
        userResponse.setFirstName(user.getFirstName());
        userResponse.setLastName(user.getLastName());
        userResponse.setWalletBalance(user.getWalletBalance());
        userResponse.setUserStatus(user.getUserStatus());
        userResponse.setCreatedAt(user.getCreatedAt());
        return userResponse;
    }




}
