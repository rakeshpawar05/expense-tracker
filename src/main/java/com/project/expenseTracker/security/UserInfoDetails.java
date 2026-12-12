package com.project.expenseTracker.security;

import com.project.expenseTracker.dto.UserDto;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

public class UserInfoDetails implements UserDetails {

    private final Long userId;
    private String username; // Changed from 'name' to 'username' for clarity
    private String password;
    private final boolean enabled;
    private List<GrantedAuthority> authorities;

    public UserInfoDetails(Long userId, String email, String password) {
        this(userId, email, password, true);
    }

    public UserInfoDetails(Long userId, String email, String password, boolean enabled) {
        this.userId = userId;
        this.username = email;
        this.password = password;
        this.enabled = enabled;
        this.authorities = List.of(new SimpleGrantedAuthority("USER"));
    }

    public UserInfoDetails(UserDto userInfo) {
        this.userId = null;
        this.username = userInfo.getEmail(); // Assuming 'name' is used as 'username'
        this.password = userInfo.getPassword();
        this.enabled = true;
        this.authorities = List.of(new SimpleGrantedAuthority("USER"));
    }

    public Long getUserId() {
        return userId;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true; // Implement your logic if you need this
    }

    @Override
    public boolean isAccountNonLocked() {
        return true; // Implement your logic if you need this
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true; // Implement your logic if you need this
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
