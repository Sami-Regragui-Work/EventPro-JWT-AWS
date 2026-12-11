package com.eventpro.service;

import com.eventpro.TestPasswords;

import com.eventpro.TestcontainersConfiguration;
import com.eventpro.domain.enums.EventStatus;
import com.eventpro.domain.enums.PaymentStatus;
import com.eventpro.domain.enums.ReservationStatus;
import com.eventpro.dto.request.events.CreateEventRequest;
import com.eventpro.dto.request.events.UpdateEventRequest;
import com.eventpro.entity.Event;
import com.eventpro.entity.reservations.Reservation;
import com.eventpro.entity.reservations.ReservationLine;
import com.eventpro.entity.tickets.EventTicketCategory;
import com.eventpro.entity.tickets.TicketCategory;
import com.eventpro.entity.transactions.Payment;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.Organizer;
import com.eventpro.exception.badrequest.ValidationException;
import com.eventpro.exception.conflict.IllegalEventStateException;
import com.eventpro.exception.notfound.ResourceNotFoundException;
import com.eventpro.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rules of the event aggregate: creation, the draft/publication split, the
 * cancellation fan-out to reservations, completion on end date, and the public
 * read paths. Complements {@link EventServiceIT} which only covers capacity.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EventServiceRulesIT {
    @Autowired EventService eventService;
    @Autowired EventRepository eventRepository;
    @Autowired EventTicketCategoryRepository eventTicketCategoryRepository;
    @Autowired OrganizerRepository organizerRepository;
    @Autowired TicketCategoryRepository ticketCategoryRepository;
    @Autowired ReservationRepository reservationRepository;
    @Autowired ReservationLineRepository reservationLineRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired RefundRepository refundRepository;
    @Autowired TicketRepository ticketRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired PromotionRepository promotionRepository;
    @Autowired Clock clock;

    @AfterEach
    void clearData() {
        this.ticketRepository.deleteAllInBatch();
        this.refundRepository.deleteAllInBatch();
        this.paymentRepository.deleteAllInBatch();
        this.reservationLineRepository.deleteAllInBatch();
        this.reservationRepository.deleteAllInBatch();
        this.eventTicketCategoryRepository.deleteAllInBatch();
        this.eventRepository.deleteAllInBatch();
        this.ticketCategoryRepository.deleteAllInBatch();
        this.promotionRepository.deleteAllInBatch();
        this.clientRepository.deleteAllInBatch();
        this.organizerRepository.deleteAllInBatch();
    }

    @Test
    void createPersistsADraftEventBoundToItsOrganizer() throws ValidationException {
        Organizer organizer = this.organizer("create");

        Event created = this.eventService.create(organizer.getId(), this.createRequest("Created"));

        assertNotNull(created.getId());
        assertEquals(EventStatus.DRAFT, created.getStatus());
        assertEquals(organizer.getId(), created.getOwner().getId());
        assertTrue(this.eventRepository.findById(created.getId()).isPresent());
    }

    @Test
    void createRejectsAnUnknownOrganizer() {
        CreateEventRequest request = this.createRequest("UnknownOrganizer");

        assertThrows(ResourceNotFoundException.class,
                () -> this.eventService.create(-1L, request));
    }

    @Test
    void createRejectsAnEndDateThatIsNotAfterTheStartDate() {
        CreateEventRequest request = this.createRequest("BadDates");
        request.setEndDate(request.getStartDate());

        assertThrows(ValidationException.class,
                () -> this.eventService.create(this.organizer("badDates").getId(), request));
    }

    @Test
    void updateRejectsAnUnknownEvent() {
        UpdateEventRequest request = new UpdateEventRequest();
        request.setLocation("Nowhere");

        assertThrows(ResourceNotFoundException.class,
                () -> this.eventService.update(this.organizer("unknownEvent").getId(), -1L, request));
    }

    @Test
    void updateRejectsAnEventOwnedByAnotherOrganizer() {
        Organizer owner = this.organizer("owner");
        Organizer intruder = this.organizer("intruder");
        Event event = this.event(owner, "foreign", 100);

        UpdateEventRequest request = new UpdateEventRequest();
        request.setLocation("Nowhere");

        assertThrows(ResourceNotFoundException.class,
                () -> this.eventService.update(intruder.getId(), event.getId(), request));
    }

    @Test
    void updateRejectsEveryLockedFieldAfterPublication() {
        Event event = this.publishedEvent("locked", 100);
        Instant now = this.clock.instant();

        UpdateEventRequest request = new UpdateEventRequest();
        request.setTitle("Another title");
        request.setStartDate(now.plus(60, ChronoUnit.DAYS));
        request.setSalesOpeningDate(now.minus(2, ChronoUnit.HOURS));
        request.setSalesClosingDate(now.plus(2, ChronoUnit.HOURS));
        request.setCapacity(90);

        IllegalEventStateException failure = assertThrows(IllegalEventStateException.class,
                () -> this.eventService.update(event.getOwner().getId(), event.getId(), request));

        assertTrue(failure.getMessage().contains("title"));
        assertTrue(failure.getMessage().contains("startDate"));
        assertTrue(failure.getMessage().contains("salesOpeningDate"));
        assertTrue(failure.getMessage().contains("salesClosingDate"));
        assertTrue(failure.getMessage().contains("capacity"));
    }

    @Test
    void updateAcceptsDescriptionAndLocationAfterPublication() throws ValidationException {
        Event event = this.publishedEvent("editable", 100);

        UpdateEventRequest request = new UpdateEventRequest();
        request.setDescription("New description");
        request.setLocation("New hall");

        Event updated = this.eventService.update(event.getOwner().getId(), event.getId(), request);

        assertEquals("New description", updated.getDescription());
        assertEquals("New hall", updated.getLocation());
    }

    @Test
    void updateRejectsACapacityBelowTheCategoryTotals() {
        Organizer organizer = this.organizer("capacity");
        Event event = this.event(organizer, "capacity", 100);
        this.category(event, 60, 10);

        UpdateEventRequest request = new UpdateEventRequest();
        request.setCapacity(50);

        assertThrows(ValidationException.class,
                () -> this.eventService.update(organizer.getId(), event.getId(), request));
    }

    @Test
    void publishMovesADraftWithCategoriesToPublished() {
        Event event = this.event(this.organizer("publish"), "publish", 100);
        this.category(event, 10, 2);

        Event published = this.eventService.publish(event.getOwner().getId(), event.getId());

        assertEquals(EventStatus.PUBLISHED, published.getStatus());
        assertEquals(EventStatus.PUBLISHED,
                this.eventRepository.findById(event.getId()).orElseThrow().getStatus());
    }

    @Test
    void publishRejectsAnEventThatIsAlreadyPublished() {
        Event event = this.publishedEvent("alreadyPublished", 100);

        assertThrows(IllegalEventStateException.class,
                () -> this.eventService.publish(event.getOwner().getId(), event.getId()));
    }

    @Test
    void publishRejectsAnEventWhoseSalesAlreadyClosed() {
        Organizer organizer = this.organizer("closedSales");
        Instant now = this.clock.instant();
        Event event = this.eventRepository.save(Event.builder()
                .title("Closed sales")
                .location("Hall")
                .startDate(now.plus(30, ChronoUnit.DAYS))
                .salesOpeningDate(now.minus(10, ChronoUnit.DAYS))
                .salesClosingDate(now.minus(1, ChronoUnit.DAYS))
                .capacity(100)
                .owner(organizer)
                .build());
        this.category(event, 10, 2);

        assertThrows(IllegalEventStateException.class,
                () -> this.eventService.publish(organizer.getId(), event.getId()));
    }

    @Test
    void publishRejectsAnEventThatAlreadyEnded() {
        Organizer organizer = this.organizer("ended");
        Instant now = this.clock.instant();
        Event event = this.eventRepository.save(Event.builder()
                .title("Ended")
                .location("Hall")
                .startDate(now.plus(30, ChronoUnit.DAYS))
                .endDate(now.minus(1, ChronoUnit.DAYS))
                .salesOpeningDate(now.minus(30, ChronoUnit.DAYS))
                .salesClosingDate(now.plus(1, ChronoUnit.HOURS))
                .capacity(100)
                .owner(organizer)
                .build());
        this.category(event, 10, 2);

        assertThrows(IllegalEventStateException.class,
                () -> this.eventService.publish(organizer.getId(), event.getId()));
    }

    @Test
    void publishRejectsAnEventWithoutCategories() {
        Event event = this.event(this.organizer("noCategory"), "noCategory", 100);

        IllegalEventStateException failure = assertThrows(IllegalEventStateException.class,
                () -> this.eventService.publish(event.getOwner().getId(), event.getId()));

        assertTrue(failure.getMessage().contains("ticket category"));
    }

    @Test
    void cancelRefundsPendingAndConfirmedReservations() {
        Organizer organizer = this.organizer("cancel");
        Event event = this.event(organizer, "cancel", 100);
        event.transitionTo(EventStatus.PUBLISHED);
        event = this.eventRepository.save(event);
        EventTicketCategory category = this.category(event, 50, 10);
        Client client = this.client("cancel");

        Reservation pending = this.reservation(event, category, client, 2, ReservationStatus.PENDING_PAYMENT, null);
        Reservation confirmed = this.reservation(event, category, client, 3, ReservationStatus.CONFIRMED, PaymentStatus.SUCCESS);

        Event canceled = this.eventService.cancel(organizer.getId(), event.getId());

        assertEquals(EventStatus.CANCELED, canceled.getStatus());
        assertEquals(ReservationStatus.CANCELED,
                this.reservationRepository.findById(pending.getId()).orElseThrow().getStatus());
        assertEquals(ReservationStatus.CANCELED,
                this.reservationRepository.findById(confirmed.getId()).orElseThrow().getStatus());
        assertEquals(1, this.refundRepository.count());
    }

    @Test
    void endRejectsADraftEvent() {
        Event event = this.event(this.organizer("endDraft"), "endDraft", 100);

        assertThrows(IllegalEventStateException.class,
                () -> this.eventService.end(event.getOwner().getId(), event.getId()));
    }

    @Test
    void endRejectsAnEventThatHasNotStartedYet() {
        Event event = this.publishedEvent("notStarted", 100);

        ValidationException failure = assertThrows(ValidationException.class,
                () -> this.eventService.end(event.getOwner().getId(), event.getId()));

        assertTrue(failure.getMessage().contains("not started"));
    }

    @Test
    void findPublicReturnsOnlyPublishedEventsWithOpenSales() {
        Organizer organizer = this.organizer("public");
        this.event(organizer, "draft", 100);
        Event open = this.publishedEvent("open", 100);
        Event closedSales = this.eventRepository.save(Event.builder()
                .title("Closed")
                .location("Hall")
                .startDate(this.clock.instant().plus(30, ChronoUnit.DAYS))
                .salesOpeningDate(this.clock.instant().minus(10, ChronoUnit.DAYS))
                .salesClosingDate(this.clock.instant().minus(1, ChronoUnit.DAYS))
                .capacity(100)
                .owner(organizer)
                .status(EventStatus.PUBLISHED)
                .build());

        Page<Event> page = this.eventService.findPublic(PageRequest.of(0, 10));

        assertEquals(1, page.getTotalElements());
        assertEquals(open.getId(), page.getContent().getFirst().getId());
        assertFalse(page.getContent().stream().anyMatch(event -> event.getId().equals(closedSales.getId())));
    }

    @Test
    void findPublicByIdRejectsADraftEvent() {
        Event event = this.event(this.organizer("publicById"), "publicById", 100);

        assertThrows(ResourceNotFoundException.class,
                () -> this.eventService.findPublicById(event.getId()));
    }

    @Test
    void findWithLockPublicByIdRejectsADraftEventAndAnUnknownId() {
        Event event = this.event(this.organizer("lockPublic"), "lockPublic", 100);

        assertThrows(ResourceNotFoundException.class,
                () -> this.eventService.findWithLockPublicById(event.getId()));
        assertThrows(ResourceNotFoundException.class,
                () -> this.eventService.findWithLockPublicById(-1L));
    }

    @Test
    void findByOrganizerScopesTheEventsToTheirOwner() {
        Organizer owner = this.organizer("scoped");
        Organizer other = this.organizer("other");
        Event owned = this.event(owner, "owned", 100);
        this.event(other, "other", 100);

        Page<Event> page = this.eventService.findByOwner(owner.getId(), PageRequest.of(0, 10));

        assertEquals(1, page.getTotalElements());
        assertEquals(owned.getId(), page.getContent().getFirst().getId());
    }

    @Test
    void ownedAndLockedLookupsRejectAnUnknownOrForeignEvent() {
        Organizer owner = this.organizer("owned");
        Organizer intruder = this.organizer("ownedIntruder");
        Event event = this.event(owner, "owned", 100);

        assertThrows(ResourceNotFoundException.class, () -> this.eventService.ownedEvent(owner.getId(), -1L));
        assertThrows(ResourceNotFoundException.class, () -> this.eventService.ownedEvent(intruder.getId(), event.getId()));
        assertThrows(ResourceNotFoundException.class, () -> this.eventService.lockOwnedEvent(intruder.getId(), event.getId()));
    }

    @Test
    void completeIfOverCompletesAPublishedEventWhoseEndDatePassed() {
        Organizer organizer = this.organizer("complete");
        Event event = this.publishedEvent("complete", 100);
        event.setEndDate(this.clock.instant().minus(1, ChronoUnit.MINUTES));
        this.eventRepository.save(event);

        this.eventService.completeIfOver(event.getId());

        assertEquals(EventStatus.COMPLETED,
                this.eventRepository.findById(event.getId()).orElseThrow().getStatus());
    }

    @Test
    void completeIfOverLeavesAFutureEventPublished() {
        Event event = this.publishedEvent("future", 100);
        event.setEndDate(this.clock.instant().plus(1, ChronoUnit.DAYS));
        this.eventRepository.save(event);

        this.eventService.completeIfOver(event.getId());

        assertEquals(EventStatus.PUBLISHED,
                this.eventRepository.findById(event.getId()).orElseThrow().getStatus());
    }

    @Test
    void completeIfOverRejectsAnUnknownEvent() {
        assertThrows(ResourceNotFoundException.class, () -> this.eventService.completeIfOver(-1L));
    }

    private CreateEventRequest createRequest(String label) {
        Instant now = this.clock.instant();
        CreateEventRequest request = new CreateEventRequest();
        request.setTitle("Event " + label);
        request.setDescription("Description " + label);
        request.setLocation("Hall " + label);
        request.setStartDate(now.plus(30, ChronoUnit.DAYS));
        request.setSalesOpeningDate(now.minus(1, ChronoUnit.HOURS));
        request.setSalesClosingDate(now.plus(1, ChronoUnit.HOURS));
        request.setCapacity(100);
        return request;
    }

    private Organizer organizer(String label) {
        return this.organizerRepository.save(Organizer.builder()
                .name("Organizer " + label)
                .email("organizer-" + label + "-" + UUID.randomUUID() + "@it.eventpro.dev")
                .password(TestPasswords.ENCODED)
                .organisationName("Organisation " + label)
                .build());
    }

    private Client client(String label) {
        return this.clientRepository.save(Client.builder()
                .name("Client " + label)
                .email("client-" + label + "-" + UUID.randomUUID() + "@it.eventpro.dev")
                .password(TestPasswords.ENCODED)
                .build());
    }

    private Event event(Organizer organizer, String label, int capacity) {
        Instant now = this.clock.instant();
        return this.eventRepository.save(Event.builder()
                .title("Event " + label)
                .location("Hall " + label)
                .startDate(now.plus(30, ChronoUnit.DAYS))
                .salesOpeningDate(now.minus(1, ChronoUnit.HOURS))
                .salesClosingDate(now.plus(1, ChronoUnit.HOURS))
                .capacity(capacity)
                .owner(organizer)
                .build());
    }

    private Event publishedEvent(String label, int capacity) {
        Event event = this.event(this.organizer(label), label, capacity);
        event.transitionTo(EventStatus.PUBLISHED);
        return this.eventRepository.save(event);
    }

    private EventTicketCategory category(Event event, int totalQuantity, int maxQuota) {
        TicketCategory ticketCategory = this.ticketCategoryRepository.save(TicketCategory.builder()
                .name("CAT_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase())
                .build());
        return this.eventTicketCategoryRepository.save(EventTicketCategory.builder()
                .unitPrice(new BigDecimal("50.00"))
                .totalQuantity(totalQuantity)
                .maxQuotaPerClient(maxQuota)
                .event(event)
                .ticketCategory(ticketCategory)
                .build());
    }

    private Reservation reservation(Event event, EventTicketCategory category, Client client, int quantity,
                                    ReservationStatus status, PaymentStatus paymentStatus) {
        Instant now = this.clock.instant();
        Reservation reservation = this.reservationRepository.save(Reservation.builder()
                .reference("RSV-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .creationDate(now)
                .expirationDate(now.plus(10, ChronoUnit.MINUTES))
                .totalAmount(new BigDecimal("50.00").multiply(BigDecimal.valueOf(quantity)))
                .client(client)
                .status(status)
                .build());
        this.reservationLineRepository.save(ReservationLine.builder()
                .quantity(quantity)
                .fixedUnitPrice(new BigDecimal("50.00"))
                .subtotal(new BigDecimal("50.00").multiply(BigDecimal.valueOf(quantity)))
                .reservation(reservation)
                .eventTicketCategory(category)
                .build());
        if (paymentStatus != null) {
            this.paymentRepository.save(Payment.builder()
                    .idempotencyKey("IDM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                    .reference("PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                    .amount(reservation.getTotalAmount())
                    .paymentDate(now)
                    .status(paymentStatus)
                    .reservation(reservation)
                    .build());
        }
        return reservation;
    }
}
