package com.incidentresponse.api.users.dto;

import java.util.UUID;

import com.incidentresponse.api.users.Role;
import com.incidentresponse.api.users.User;

public class UserResponse {
    private final UUID id;
    private final String firstName;
    private final String lastName;
    private final Role role;

    public UserResponse(UUID id, String firstName, String lastName, Role role) {
        this.id = id;
        this.firstName = firstName;
        this.lastName = lastName;
        this.role = role;
    }

    public static UserResponse from(User user) {
        return new UserResponse(
            user.getId(),
            user.getFirstName(),
            user.getLastName(),
            user.getRole()
        );
    }

    public UUID getId() { return id; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public Role getRole() { return role; }
}
