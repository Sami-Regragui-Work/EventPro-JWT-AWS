package com.eventpro.controller.users;

import com.eventpro.controller.ApiPaths;
import com.eventpro.dto.response.PageResponse;
import com.eventpro.dto.response.users.ClientResponse;
import com.eventpro.dto.response.users.OrganizerResponse;
import com.eventpro.dto.response.users.UserSummaryResponse;
import com.eventpro.mapper.UserMapper;
import com.eventpro.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiPaths.ADMIN)
@RequiredArgsConstructor
public class AdminUserController {
    private final UserService service;
    private final UserMapper mapper;

    @GetMapping("/users")
    public PageResponse<UserSummaryResponse> getUsers(@PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return PageResponse.of(this.service.findAll(pageable).map(this.mapper::toSummary));
    }

    @GetMapping("/organizers/{id}")
    public OrganizerResponse getOrganizer(@PathVariable Long id) {
        return this.mapper.toOrganizer(this.service.getOrganizer(id));
    }

    @GetMapping("/clients/{id}")
    public ClientResponse getClient(@PathVariable Long id) {
        return this.mapper.toClient(this.service.getClient(id));
    }
}
