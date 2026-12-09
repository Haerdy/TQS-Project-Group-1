package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.User;
import com.tahelaev.tahelaev.dto.UserDto;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service 
public class UserService {

    public UserDto createEndUser(String name, String email, String password, String address, UUID fleetId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public UserDto getUserById(UUID id) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public List<UserDto> getUsersByFleet(UUID fleetId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public UserDto toDto(User user) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
