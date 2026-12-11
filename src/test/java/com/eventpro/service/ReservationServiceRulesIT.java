package com.eventpro.service;

import com.eventpro.TestPasswords;

import com.eventpro.ReservationRequests;

import com.eventpro.TestcontainersConfiguration;
import com.eventpro.domain.enums.DiscountType;
import com.eventpro.domain.enums.EventStatus;
import com.eventpro.domain.enums.PaymentStatus;
import com.eventpro.domain.enums.ReservationStatus;
import com.eventpro.dto.request.reservations.CreateReservationRequest;
import com.eventpro.dto.request.reservations.ReservationLineRequest;
import com.eventpro.entity.Event;
import com.eventpro.entity.reservations.Reservation;
import com.eventpro.entity.reservations.ReservationLine;
import com.eventpro.entity.tickets.EventTicketCategory;
import com.eventpro.entity.tickets.TicketCategory;
import com.eventpro.entity.transactions.Payment;
import com.eventpro.entity.transactions.Promotion;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.Organizer;
import com.eventpro.exception.badrequest.ValidationException;
import com.eventpro.exception.conflict.CancellationTooLateException;
import com.eventpro.exception.conflict.IllegalEventStateException;
import com.eventpro.exception.conflict.IllegalReservationStateException;
import com.eventpro.exception.conflict.InsufficientStockException;
import com.eventpro.exception.conflict.PromotionUnavailableException;
import com.eventpro.exception.notfound.ResourceNotFoundException;
import com.eventpro.repository.ClientRepository;
import com.eventpro.repository.EventRepository;
import com.eventpro.repository.EventTicketCategoryRepository;
import com.eventpro.repository.OrganizerRepository;
import com.eventpro.repository.PaymentRepository;
import com.eventpro.repository.PromotionRepository;
import com.eventpro.repository.RefundRepository;
import com.eventpro.repository.ReservationLineRepository;
import com.eventpro.repository.ReservationRepository;
import com.eventpro.repository.TicketCategoryRepository;
import com.eventpro.repository.TicketRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Guards, cancellation and expiry rules of {@link ReservationService}: the sales
 * window, request shape, stock/quota, promotion resolution, ownership, and the
 * 48-hour cancellation policy.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ReservationServiceRulesIT {
    @Autowired ReservationService reservationService;
    @Autowired ReservationRepository reservationRepository;
    @Autowired ReservationLineRepository reservationLineRepository;
    @Autowired EventTicketCategoryRepository eventTicketCategoryRepository;
    @Autowired EventRepository eventRepository;
    @Autowired OrganizerRepository organizerRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired TicketCategoryRepository ticketCategoryRepository;
    @Autowired PromotionRepository promotionRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired RefundRepository refundRepository;
    @Autowired TicketRepository ticketRepository;
    @Autowired Clock clock;

    @AfterEach
    void clearData() {
        this.ticketRepository.deleteAllInBatch();
        this.refundRepository.deleteAllInBatch();
        this.paymentRepository.deleteAllInBatch();
        this.reservationLineRepository.deleteAllInBatch();
        this.reservationRepository.deleteAllInBatch();
        this.eventTicketCategoryRepository.deleteAllInBatch();
        this.promotionRepository.deleteAllInBatch();
        this.eventRepository.deleteAllInBatch();
        this.ticketCategoryRepository.deleteAllInBatch();
        this.clientRepository.deleteAllInBatch();
        this.organizerRepository.deleteAllInBatch();
    }

    @Test
    void createRejectsSalesThatHaveNotOpenedYet() {
        Fixture fixture = this.fixture("notOpen", 10, 10, this.clock.instant().plus(1, ChronoUnit.HOURS),
                this.clock.instant().plus(2, ChronoUnit.HOURS), this.clock.instant().plus(30, ChronoUnit.DAYS));

        assertThrows(IllegalEventStateException.class,
                () -> this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(fixture.category().getId(), 1, null), fixture.event().getId())));
    }

    @Test
    void createRejectsSalesThatHaveClosed() {
        Fixture fixture = this.fixture("closed", 10, 10, this.clock.instant().minus(2, ChronoUnit.HOURS),
                this.clock.instant().minus(1, ChronoUnit.HOURS), this.clock.instant().plus(30, ChronoUnit.DAYS));

        assertThrows(IllegalEventStateException.class,
                () -> this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(fixture.category().getId(), 1, null), fixture.event().getId())));
    }

    @Test
    void createRejectsAReservationWithoutLines() {
        Fixture fixture = this.fixture("empty", 10, 10);

        CreateReservationRequest request = new CreateReservationRequest();
        request.setReservationLines(List.of());

        assertThrows(ValidationException.class,
                () -> this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(request, fixture.event().getId())));
    }

    @Test
    void createRejectsTheSameCategoryTwice() {
        Fixture fixture = this.fixture("duplicateLine", 10, 10);
        ReservationLineRequest line = this.line(fixture.category().getId(), 1);

        CreateReservationRequest request = new CreateReservationRequest();
        request.setReservationLines(List.of(line, this.line(fixture.category().getId(), 1)));

        assertThrows(ValidationException.class,
                () -> this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(request, fixture.event().getId())));
    }

    @Test
    void createRejectsACategoryBelongingToAnotherEvent() {
        Fixture fixture = this.fixture("foreignCategory", 10, 10);
        Fixture other = this.fixture("foreignOther", 10, 10);

        assertThrows(ResourceNotFoundException.class,
                () -> this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(other.category().getId(), 1, null), fixture.event().getId())));
    }

    @Test
    void createRejectsACategoryThatIsSoldOut() throws ValidationException {
        Fixture fixture = this.fixture("soldOut", 1, 10);

        this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(fixture.category().getId(), 1, null), fixture.event().getId()));

        assertThrows(InsufficientStockException.class,
                () -> this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(fixture.category().getId(), 1, null), fixture.event().getId())));
    }

    @Test
    void createRejectsAnUnknownPromotionCode() {
        Fixture fixture = this.fixture("unknownPromo", 10, 10);

        assertThrows(ResourceNotFoundException.class,
                () -> this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(fixture.category().getId(), 1, "NOPE"), fixture.event().getId())));
    }

    @Test
    void createRejectsAnExpiredPromotion() {
        Fixture fixture = this.fixture("expiredPromo", 10, 10);
        LocalDate today = LocalDate.now(this.clock);
        this.promotionRepository.save(Promotion.builder()
                .code("OLD")
                .discountType(DiscountType.PERCENTAGE)
                .discountValue(new BigDecimal("10"))
                .startDate(today.minusDays(10))
                .endDate(today.minusDays(1))
                .usageLimit(10)
                .event(fixture.event())
                .build());

        assertThrows(PromotionUnavailableException.class,
                () -> this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(fixture.category().getId(), 1, "old"), fixture.event().getId())));
    }

    @Test
    void getByReferenceRejectsAnUnknownReference() {
        Fixture fixture = this.fixture("unknownRef", 10, 10);

        assertThrows(ResourceNotFoundException.class,
                () -> this.reservationService.getByReference(fixture.client().getId(), "RSV-MISSING"));
    }

    @Test
    void getByReferenceRejectsAReservationOfAnotherClient() throws ValidationException {
        Fixture fixture = this.fixture("foreignRef", 10, 10);
        Reservation reservation = this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(fixture.category().getId(), 1, null), fixture.event().getId()));
        Client intruder = this.client("foreignRefIntruder");

        assertThrows(ResourceNotFoundException.class,
                () -> this.reservationService.getByReference(intruder.getId(), reservation.getReference()));
    }

    @Test
    void cancelByClientCancelsAPendingReservation() throws ValidationException {
        Fixture fixture = this.fixture("cancelPending", 10, 10);
        Reservation reservation = this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(fixture.category().getId(), 1, null), fixture.event().getId()));

        Reservation canceled = this.reservationService.cancelByClient(fixture.client().getId(), reservation.getReference());

        assertEquals(ReservationStatus.CANCELED, canceled.getStatus());
        assertEquals(ReservationStatus.CANCELED,
                this.reservationRepository.findById(reservation.getId()).orElseThrow().getStatus());
    }

    @Test
    void cancelByClientRefundsAConfirmedReservationMoreThanTwoDaysAhead() throws ValidationException {
        Fixture fixture = this.fixture("cancelConfirmed", 10, 10);
        Reservation reservation = this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(fixture.category().getId(), 1, null), fixture.event().getId()));
        this.confirm(reservation);

        Reservation canceled = this.reservationService.cancelByClient(fixture.client().getId(), reservation.getReference());

        assertEquals(ReservationStatus.CANCELED, canceled.getStatus());
        assertEquals(1, this.refundRepository.count());
    }

    @Test
    void cancelByClientRejectsAConfirmedReservationWithinTwoDays() throws ValidationException {
        Fixture near = this.fixture("cancelLate", 10, 10, this.clock.instant().minus(1, ChronoUnit.HOURS),
                this.clock.instant().plus(1, ChronoUnit.HOURS), this.clock.instant().plus(1, ChronoUnit.DAYS));
        Reservation reservation = this.reservationService.create(near.client().getId(), ReservationRequests.forEvent(this.request(near.category().getId(), 1, null), near.event().getId()));
        this.confirm(reservation);

        assertThrows(CancellationTooLateException.class,
                () -> this.reservationService.cancelByClient(near.client().getId(), reservation.getReference()));
    }

    @Test
    void cancelByClientRejectsAnAlreadyCanceledReservation() throws ValidationException {
        Fixture fixture = this.fixture("cancelTwice", 10, 10);
        Reservation reservation = this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(fixture.category().getId(), 1, null), fixture.event().getId()));
        this.reservationService.cancelByClient(fixture.client().getId(), reservation.getReference());

        assertThrows(IllegalReservationStateException.class,
                () -> this.reservationService.cancelByClient(fixture.client().getId(), reservation.getReference()));
    }

    @Test
    void expireLeavesANotYetExpiredReservationPending() throws ValidationException {
        Fixture fixture = this.fixture("notExpired", 10, 10);
        Reservation reservation = this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(fixture.category().getId(), 1, null), fixture.event().getId()));

        this.reservationService.expire(reservation.getId());

        assertEquals(ReservationStatus.PENDING_PAYMENT,
                this.reservationRepository.findById(reservation.getId()).orElseThrow().getStatus());
    }

    @Test
    void expireReleasesThePromotionUsage() throws ValidationException {
        Fixture fixture = this.fixture("expirePromo", 10, 10);
        LocalDate today = LocalDate.now(this.clock);
        Promotion promotion = this.promotionRepository.save(Promotion.builder()
                .code("EXPIRING")
                .discountType(DiscountType.PERCENTAGE)
                .discountValue(new BigDecimal("10"))
                .startDate(today.minusDays(1))
                .endDate(today.plusDays(10))
                .usageLimit(10)
                .usageCount(0)
                .event(fixture.event())
                .build());
        Reservation reservation = this.reservationService.create(fixture.client().getId(), ReservationRequests.forEvent(this.request(fixture.category().getId(), 1, "expiring"), fixture.event().getId()));
        reservation.setExpirationDate(this.clock.instant().minusSeconds(1));
        this.reservationRepository.save(reservation);

        this.reservationService.expire(reservation.getId());

        assertEquals(ReservationStatus.EXPIRED,
                this.reservationRepository.findById(reservation.getId()).orElseThrow().getStatus());
        assertEquals(0, this.promotionRepository.findById(promotion.getId()).orElseThrow().getUsageCount());
    }

    private void confirm(Reservation reservation) {
        reservation.transitionTo(ReservationStatus.CONFIRMED);
        this.reservationRepository.save(reservation);
        this.paymentRepository.save(Payment.builder()
                .idempotencyKey("IDM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .reference("PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .amount(reservation.getTotalAmount())
                .paymentDate(this.clock.instant())
                .status(PaymentStatus.SUCCESS)
                .reservation(reservation)
                .build());
    }

    private Client client(String label) {
        return this.clientRepository.save(Client.builder()
                .name("Client " + label)
                .email("client-" + label + "-" + UUID.randomUUID() + "@it.eventpro.dev")
                .password(TestPasswords.ENCODED)
                .build());
    }

    private Fixture fixture(String label, int totalQuantity, int maxQuota) {
        return this.fixture(label, totalQuantity, maxQuota, this.clock.instant().minus(1, ChronoUnit.HOURS),
                this.clock.instant().plus(1, ChronoUnit.HOURS), this.clock.instant().plus(30, ChronoUnit.DAYS));
    }

    private Fixture fixture(String label, int totalQuantity, int maxQuota,
                            Instant salesOpen, Instant salesClose, Instant startDate) {
        String suffix = label + "-" + UUID.randomUUID();

        Organizer organizer = this.organizerRepository.save(Organizer.builder()
                .name("Organizer " + label)
                .email("organizer-" + suffix + "@it.eventpro.dev")
                .password(TestPasswords.ENCODED)
                .organisationName("Organisation " + label)
                .build());

        Client client = this.client(label);

        Event event = this.eventRepository.save(Event.builder()
                .title("Event " + label)
                .location("Hall " + label)
                .startDate(startDate)
                .salesOpeningDate(salesOpen)
                .salesClosingDate(salesClose)
                .capacity(100)
                .owner(organizer)
                .build());
        event.transitionTo(EventStatus.PUBLISHED);
        event = this.eventRepository.save(event);

        TicketCategory ticketCategory = this.ticketCategoryRepository.save(TicketCategory.builder()
                .name("CAT_" + suffix.toUpperCase().replace("-", "_"))
                .build());
        EventTicketCategory category = this.eventTicketCategoryRepository.save(EventTicketCategory.builder()
                .unitPrice(new BigDecimal("50.00"))
                .totalQuantity(totalQuantity)
                .maxQuotaPerClient(maxQuota)
                .event(event)
                .ticketCategory(ticketCategory)
                .build());

        return new Fixture(organizer, client, event, category);
    }

    private ReservationLineRequest line(Long categoryId, int quantity) {
        ReservationLineRequest line = new ReservationLineRequest();
        line.setEventTicketCategoryId(categoryId);
        line.setQuantity(quantity);
        return line;
    }

    private CreateReservationRequest request(Long categoryId, int quantity, String promotionCode) {
        CreateReservationRequest request = new CreateReservationRequest();
        request.setPromotionCode(promotionCode);
        request.setReservationLines(List.of(this.line(categoryId, quantity)));
        return request;
    }

    private record Fixture(Organizer organizer, Client client, Event event, EventTicketCategory category) {}
}
