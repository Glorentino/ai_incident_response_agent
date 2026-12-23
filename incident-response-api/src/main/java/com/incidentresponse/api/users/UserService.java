package com.incidentresponse.api.users;

import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidentresponse.api.users.dto.UserResponse;

@Service 
public class UserService {
    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> getAll() {
        return userRepository.findAll(Sort.by("firstName", "lastName"))
            .stream()
            .map(UserResponse::from)
            .toList();
    }
}
