package com.eventpro.entity.users;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity @Table(name = "organizers")
@SuperBuilder
@Getter @Setter @NoArgsConstructor
public class Organizer extends User {
    @Column(nullable = false)
    private String organisationName;
}
