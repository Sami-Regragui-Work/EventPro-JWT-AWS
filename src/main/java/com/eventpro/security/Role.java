package com.eventpro.security;

import com.eventpro.entity.users.Administrator;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.ControlAgent;
import com.eventpro.entity.users.Organizer;
import com.eventpro.entity.users.User;

public enum Role {
    ADMIN,
    ORGANIZER,
    AGENT_CONTROLE,
    CLIENT;

    public String authority() {
        return "ROLE_" + this.name();
    }

    public static Role of(User user) {
        return switch (user) {
            case Administrator _ -> ADMIN;
            case Organizer _ -> ORGANIZER;
            case ControlAgent _ -> AGENT_CONTROLE;
            case Client _ -> CLIENT;
            default -> throw new IllegalStateException("Unknown user type: " + user.getClass());
        };
    }
}
