package com.eventpro.security;

import com.eventpro.TestPasswords;
import com.eventpro.TestcontainersConfiguration;
import com.eventpro.domain.enums.EventStatus;
import com.eventpro.domain.enums.PaymentStatus;
import com.eventpro.domain.enums.TicketStatus;
import com.eventpro.entity.Event;
import com.eventpro.entity.reservations.Reservation;
import com.eventpro.entity.reservations.ReservationLine;
import com.eventpro.entity.tickets.EventTicketCategory;
import com.eventpro.entity.tickets.Ticket;
import com.eventpro.entity.tickets.TicketCategory;
import com.eventpro.entity.transactions.Payment;
import com.eventpro.entity.users.Administrator;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.ControlAgent;
import com.eventpro.entity.users.Organizer;
import com.eventpro.entity.users.User;
import com.eventpro.repository.EventRepository;
import com.eventpro.repository.EventTicketCategoryRepository;
import com.eventpro.repository.PaymentRepository;
import com.eventpro.repository.PromotionRepository;
import com.eventpro.repository.RefreshTokenRepository;
import com.eventpro.repository.RefundRepository;
import com.eventpro.repository.ReservationLineRepository;
import com.eventpro.repository.ReservationRepository;
import com.eventpro.repository.TicketCategoryRepository;
import com.eventpro.repository.TicketRepository;
import com.eventpro.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
abstract class AbstractSecurityIT {

    @Autowired protected MockMvc mockMvc;
    @Autowired protected UserRepository userRepository;
    @Autowired protected EventRepository eventRepository;
    @Autowired protected EventTicketCategoryRepository eventTicketCategoryRepository;
    @Autowired protected TicketCategoryRepository ticketCategoryRepository;
    @Autowired protected ReservationRepository reservationRepository;
    @Autowired protected ReservationLineRepository reservationLineRepository;
    @Autowired protected PaymentRepository paymentRepository;
    @Autowired protected TicketRepository ticketRepository;
    @Autowired protected RefundRepository refundRepository;
    @Autowired protected PromotionRepository promotionRepository;
    @Autowired protected RefreshTokenRepository refreshTokenRepository;
    @Autowired protected Clock clock;
    @Autowired protected JwtService jwtService;

    @AfterEach
    void cleanDatabase() {
        this.refreshTokenRepository.deleteAllInBatch();
        this.refundRepository.deleteAllInBatch();
        this.ticketRepository.deleteAllInBatch();
        this.paymentRepository.deleteAllInBatch();
        this.reservationLineRepository.deleteAllInBatch();
        this.reservationRepository.deleteAllInBatch();
        this.eventTicketCategoryRepository.deleteAllInBatch();
        this.promotionRepository.deleteAllInBatch();
        this.eventRepository.deleteAllInBatch();
        this.ticketCategoryRepository.deleteAllInBatch();
        this.userRepository.deleteAll();
    }

    protected Administrator anAdmin() {
        return this.userRepository.save(Administrator.builder()
                .name("Admin " + this.uniq())
                .email("admin-" + this.uniq() + "@it.eventpro.dev")
                .password(TestPasswords.ENCODED)
                .build());
    }

    protected Organizer anOrganizer() {
        return this.userRepository.save(Organizer.builder()
                .name("Organizer " + this.uniq())
                .email("organizer-" + this.uniq() + "@it.eventpro.dev")
                .password(TestPasswords.ENCODED)
                .organisationName("Organisation " + this.uniq())
                .build());
    }

    protected ControlAgent anAgent() {
        return this.userRepository.save(ControlAgent.builder()
                .name("Agent " + this.uniq())
                .email("agent-" + this.uniq() + "@it.eventpro.dev")
                .password(TestPasswords.ENCODED)
                .build());
    }

    protected Client aClient() {
        return this.userRepository.save(Client.builder()
                .name("Client " + this.uniq())
                .email("client-" + this.uniq() + "@it.eventpro.dev")
                .password(TestPasswords.ENCODED)
                .phone("+000000001")
                .build());
    }

    protected Event aPublishedEvent(User owner) {
        Instant now = this.clock.instant();
        Event event = Event.builder()
                .title("Event " + this.uniq())
                .location("Hall " + this.uniq())
                .startDate(now.plus(30, ChronoUnit.DAYS))
                .salesOpeningDate(now.minus(1, ChronoUnit.HOURS))
                .salesClosingDate(now.plus(1, ChronoUnit.HOURS))
                .capacity(100)
                .owner(owner)
                .build();
        event.transitionTo(EventStatus.PUBLISHED);
        return this.eventRepository.save(event);
    }

    protected EventTicketCategory aCategory(Event event) {
        TicketCategory ticketCategory = this.ticketCategoryRepository.save(
                TicketCategory.builder().name("CAT_" + this.uniq().replace("-", "")).build());
        return this.eventTicketCategoryRepository.save(EventTicketCategory.builder()
                .unitPrice(new BigDecimal("50.00"))
                .totalQuantity(10)
                .maxQuotaPerClient(10)
                .event(event)
                .ticketCategory(ticketCategory)
                .build());
    }

    protected Reservation aReservation(Client client, EventTicketCategory category) {
        Instant now = this.clock.instant();
        Reservation reservation = this.reservationRepository.save(Reservation.builder()
                .reference("RSV-" + this.uniq())
                .creationDate(now)
                .expirationDate(now.plus(15, ChronoUnit.MINUTES))
                .totalAmount(category.getUnitPrice())
                .client(client)
                .build());
        ReservationLine line = this.reservationLineRepository.save(ReservationLine.builder()
                .quantity(1)
                .fixedUnitPrice(category.getUnitPrice())
                .subtotal(category.getUnitPrice())
                .reservation(reservation)
                .eventTicketCategory(category)
                .build());
        reservation.setReservationLines(java.util.List.of(line));
        return reservation;
    }

    protected ReservationLine theOnlyLine(Reservation reservation) {
        return this.reservationLineRepository.findAll().stream()
                .filter(line -> line.getReservation().getId().equals(reservation.getId()))
                .findFirst()
                .orElseThrow();
    }

    protected Ticket aValidTicket(ReservationLine line) {
        return this.ticketRepository.save(Ticket.builder()
                .code("TCK-" + this.uniq())
                .issueDate(this.clock.instant())
                .status(TicketStatus.VALID)
                .reservationLine(line)
                .build());
    }

    protected Payment aSuccessfulPayment(Reservation reservation) {
        return this.paymentRepository.save(Payment.builder()
                .idempotencyKey("IDEMP-" + this.uniq())
                .reference("PAY-" + this.uniq())
                .amount(reservation.getTotalAmount())
                .paymentDate(this.clock.instant())
                .status(PaymentStatus.SUCCESS)
                .reservation(reservation)
                .build());
    }

    protected RequestPostProcessor as(User user) {
        String token = TestTokens.accessTokenFor(this.jwtService, user);
        return request -> {
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            return request;
        };
    }

    protected String uniq() {
        return UUID.randomUUID().toString();
    }

    protected static final String ANY_PASSWORD = "Definitely-Wrong-1";
}
