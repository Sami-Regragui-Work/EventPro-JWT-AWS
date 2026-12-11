package com.eventpro.controller.users;

import com.eventpro.controller.ApiPaths;
import com.eventpro.dto.response.users.ClientResponse;
import com.eventpro.mapper.UserMapper;
import com.eventpro.security.CurrentUser;
import com.eventpro.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiPaths.CLIENT_ME)
@RequiredArgsConstructor
public class ClientController {

    private final UserService service;
    private final UserMapper mapper;

    @GetMapping
    public ClientResponse get(CurrentUser currentUser) {
        return this.mapper.toClient(this.service.getClient(currentUser.id()));
    }
}
