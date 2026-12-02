package com.techpath.service;

import com.techpath.dto.AuthRequest;
import com.techpath.dto.AuthResponse;
import com.techpath.model.User;
import com.techpath.repository.UserRepository;
import com.techpath.security.JwtUtil;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public AuthResponse register(AuthRequest request) {
        String email = normalize(request.getEmail());
        String firstName = request.getFirstName() == null ? "" : request.getFirstName().strip();
        String lastName = request.getLastName() == null ? null : request.getLastName().strip();
        if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || email.length() > 254
            || firstName.isEmpty() || firstName.length() > 255 || (lastName != null && lastName.length() > 255)
            || !validPassword(request.getPassword()) || request.getPassword().length() < 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid email, name, and password.");
        }

        var user = new User();
        user.setEmail(email);
        user.setFirstName(firstName);
        user.setLastName(lastName);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        try {
            return responseFor(userRepository.save(user));
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered.");
        }
    }

    public AuthResponse login(AuthRequest request) {
        String email = normalize(request.getEmail());
        if (email.isEmpty() || email.length() > 254 || !validPassword(request.getPassword())) {
            throw invalidCredentials();
        }
        User user = userRepository.findByEmail(email).orElseThrow(AuthService::invalidCredentials);
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw invalidCredentials();
        }
        return responseFor(user);
    }

    private AuthResponse responseFor(User user) {
        return new AuthResponse(jwtUtil.generateToken(user.getId()), user.getId(), user.getEmail(), user.getFirstName());
    }

    private static boolean validPassword(String password) {
        return password != null && !password.isEmpty() && password.length() <= 72
            && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private static String normalize(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    private static ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password.");
    }
}
