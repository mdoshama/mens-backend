package com.example.menbackend.security;



import com.example.menbackend.entity.AppUser;
import com.example.menbackend.exception.ResourceNotFoundException;
import com.example.menbackend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AuthUtils {

    private final UserRepository userRepository;

    public AppUser getCurrentUser() {
        String email = SecurityContextHolder.getContext()
                .getAuthentication()
                .getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "User not found"));
    }

    public Long getCurrentUserId() {
        return getCurrentUser().getId();
    }
}