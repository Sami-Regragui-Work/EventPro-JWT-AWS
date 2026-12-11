package com.eventpro.service;

import com.eventpro.entity.tickets.Ticket;
import com.eventpro.entity.users.User;
import com.eventpro.exception.notfound.ResourceNotFoundException;
import com.eventpro.repository.TicketRepository;
import com.eventpro.repository.UserRepository;
import com.eventpro.security.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
@RequiredArgsConstructor
@Transactional(rollbackFor = Exception.class)
public class CheckInService {
    private final TicketRepository repository;
    private final UserRepository userRepository;
    private final Clock clock;

    public Ticket scan(Long userId, String ticketCode) {
        User user = this.userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Agent " + userId + " not found"));

        Role role = Role.of(user);
        if (role != Role.AGENT_CONTROLE && role != Role.ADMIN)
            throw new AccessDeniedException("You do not have permission to perform this action");

        Ticket ticket = this.repository.findWithLockByCode(ticketCode)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket " + ticketCode + " not found"));

        ticket.scan(this.clock.instant());
        return ticket;
    }
}
