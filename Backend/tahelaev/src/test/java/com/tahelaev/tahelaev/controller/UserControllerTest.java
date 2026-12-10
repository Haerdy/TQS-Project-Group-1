package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.UserDto;
import com.tahelaev.tahelaev.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @Test
    void createEndUser_returnsCreatedUser() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID fleetId = UUID.randomUUID();
        UserDto created = UserDto.builder()
                .id(userId)
                .name("Maria Silva")
                .email("maria@alfa.test")
                .role("END_USER")
                .fleetId(fleetId)
                .address("Rua das Flores 10")
                .build();

        when(userService.createEndUser("Maria Silva", "maria@alfa.test", "password123", "Rua das Flores 10", fleetId))
                .thenReturn(created);

        String body = """
                {
                  "name": "Maria Silva",
                  "email": "maria@alfa.test",
                  "address": "Rua das Flores 10",
                  "fleetId": "%s"
                }
                """.formatted(fleetId);

        mockMvc.perform(post("/api/users/end-users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", is(userId.toString())))
                .andExpect(jsonPath("$.email", is("maria@alfa.test")));
    }

    @Test
    void getUserById_andGetUsersByFleet_returnUsers() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID fleetId = UUID.randomUUID();
        UserDto user = UserDto.builder()
                .id(userId)
                .name("Maria Silva")
                .email("maria@alfa.test")
                .fleetId(fleetId)
                .build();

        when(userService.getUserById(userId)).thenReturn(user);
        when(userService.getUsersByFleet(fleetId)).thenReturn(List.of(user));

        mockMvc.perform(get("/api/users/{id}", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(userId.toString())));

        mockMvc.perform(get("/api/users/fleet/{fleetId}", fleetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name", is("Maria Silva")));

        verify(userService).getUserById(userId);
        verify(userService).getUsersByFleet(fleetId);
    }
}
