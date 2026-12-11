package com.eventpro.service;

import com.eventpro.TestPasswords;

import com.eventpro.TestcontainersConfiguration;
import com.eventpro.domain.enums.EventStatus;
import com.eventpro.domain.enums.PaymentStatus;
import com.eventpro.domain.enums.ReservationStatus;
import com.eventpro.dto.request.tickets.AttachTicketCategoryRequest;
import com.eventpro.dto.request.tickets.UpdateTicketCategoryRequest;
import com.eventpro.entity.Event;
import com.eventpro.entity.reservations.Reservation;
import com.eventpro.entity.reservations.ReservationLine;
import com.eventpro.entity.tickets.EventTicketCategory;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.Organizer;
import com.eventpro.exception.badrequest.ValidationException;
import com.eventpro.exception.conflict.DuplicateTicketCategoryException;
import com.eventpro.exception.conflict.IllegalEventStateException;
import com.eventpro.exception.conflict.InsufficientStockException;
import com.eventpro.exception.conflict.TicketCategoryInUseException;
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
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Business rules of the event/category aggregate: stock reporting, the draft-only
 * attach/remove window, and the publication rules on price, quota and quantity.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EventTicketCategoryServiceRulesIT {
    @Autowired EventTicketCategoryService service;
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
    void listSplitsReservedAndSoldQuantities() {
        Organizer organizer = this.organizer("list");
        Event event = this.draftEvent(organizer, "list", 100);
        EventTicketCategory category = this.attach(event, organizer, "Gala", 50, 10);
        Client client = this.client("list");

        this.reservation(category, client, 2, ReservationStatus.PENDING_PAYMENT, null);
        this.reservation(category, client, 3, ReservationStatus.CONFIRMED, PaymentStatus.SUCCESS);

        List<EventTicketCategoryService.CategoryStock> stocks = this.service.list(organizer.getId(), event.getId());

        assertEquals(1, stocks.size());
        EventTicketCategoryService.CategoryStock stock = stocks.getFirst();
        assertEquals(category.getId(), stock.category().getId());
        assertEquals(2, stock.reservedQuantity());
        assertEquals(3, stock.soldQuantity());
        assertEquals(45, stock.availableQuantity());
    }

    @Test
    void listReportsTheWholeStockWhenNothingIsReserved() {
        Organizer organizer = this.organizer("listEmpty");
        Event event = this.draftEvent(organizer, "listEmpty", 100);
        this.attach(event, organizer, "Seated", 40, 4);

        List<EventTicketCategoryService.CategoryStock> stocks = this.service.list(organizer.getId(), event.getId());

        assertEquals(1, stocks.size());
        assertEquals(0, stocks.getFirst().reservedQuantity());
        assertEquals(0, stocks.getFirst().soldQuantity());
        assertEquals(40, stocks.getFirst().availableQuantity());
    }

    @Test
    void listRejectsAnEventOwnedByAnotherOrganizer() {
        Organizer owner = this.organizer("listOwner");
        Organizer intruder = this.organizer("listIntruder");
        Event event = this.draftEvent(owner, "listOwner", 100);

        assertThrows(ResourceNotFoundException.class,
                () -> this.service.list(intruder.getId(), event.getId()));
    }

    @Test
    void availableSeatsIsEmptyForNoEvents() {
        assertTrue(this.service.availableSeatsByEventId(List.of()).isEmpty());
    }

    @Test
    void availableSeatsSubtractsCommittedReservations() {
        Organizer organizer = this.organizer("seats");
        Event event = this.draftEvent(organizer, "seats", 100);
        EventTicketCategory category = this.attach(event, organizer, "Standing", 100, 10);
        this.reservation(category, this.client("seats"), 10, ReservationStatus.PENDING_PAYMENT, null);

        Map<Long, Long> seats = this.service.availableSeatsByEventId(List.of(event.getId()));

        assertEquals(90L, seats.get(event.getId()));
    }

    @Test
    void attachRejectsAPublishedEvent() {
        Organizer organizer = this.organizer("attachPublished");
        Event event = this.draftEvent(organizer, "attachPublished", 100);
        event.transitionTo(EventStatus.PUBLISHED);
        this.eventRepository.save(event);

        assertThrows(IllegalEventStateException.class,
                () -> this.service.attach(organizer.getId(), event.getId(), this.attachRequest("Late", 10, 2)));
    }

    @Test
    void attachRejectsTheSameCategoryTwice() {
        Organizer organizer = this.organizer("duplicate");
        Event event = this.draftEvent(organizer, "duplicate", 100);
        this.attach(event, organizer, "Balcony", 10, 2);

        assertThrows(DuplicateTicketCategoryException.class,
                () -> this.service.attach(organizer.getId(), event.getId(), this.attachRequest("Balcony", 10, 2)));
    }

    @Test
    void attachRejectsAQuotaAboveTheTotalQuantity() {
        Organizer organizer = this.organizer("quota");
        Event event = this.draftEvent(organizer, "quota", 100);

        assertThrows(ValidationException.class,
                () -> this.service.attach(organizer.getId(), event.getId(), this.attachRequest("Quota", 5, 6)));
    }

    @Test
    void attachRejectsStockThatExceedsTheEventCapacity() {
        Organizer organizer = this.organizer("attachCapacity");
        Event event = this.draftEvent(organizer, "attachCapacity", 10);

        assertThrows(ValidationException.class,
                () -> this.service.attach(organizer.getId(), event.getId(), this.attachRequest("TooMany", 20, 2)));
    }

    @Test
    void updateRejectsAnUnknownCategory() {
        Organizer organizer = this.organizer("updateUnknown");
        Event event = this.draftEvent(organizer, "updateUnknown", 100);
        UpdateTicketCategoryRequest request = new UpdateTicketCategoryRequest();
        request.setTotalQuantity(10);

        assertThrows(ResourceNotFoundException.class,
                () -> this.service.update(organizer.getId(), event.getId(), -1L, request));
    }

    @Test
    void updateRejectsAPriceChangeAfterPublication() {
        Organizer organizer = this.organizer("updatePrice");
        Event event = this.draftEvent(organizer, "updatePrice", 100);
        EventTicketCategory category = this.attach(event, organizer, "Price", 10, 2);
        this.publish(event);

        UpdateTicketCategoryRequest request = new UpdateTicketCategoryRequest();
        request.setUnitPrice(new BigDecimal("99.00"));

        IllegalEventStateException failure = assertThrows(IllegalEventStateException.class,
                () -> this.service.update(organizer.getId(), event.getId(), category.getId(), request));
        assertTrue(failure.getMessage().contains("unitPrice"));
    }

    @Test
    void updateRejectsAQuotaChangeAfterPublication() {
        Organizer organizer = this.organizer("updateQuota");
        Event event = this.draftEvent(organizer, "updateQuota", 100);
        EventTicketCategory category = this.attach(event, organizer, "Quota", 10, 2);
        this.publish(event);

        UpdateTicketCategoryRequest request = new UpdateTicketCategoryRequest();
        request.setMaxQuotaPerClient(5);

        IllegalEventStateException failure = assertThrows(IllegalEventStateException.class,
                () -> this.service.update(organizer.getId(), event.getId(), category.getId(), request));
        assertTrue(failure.getMessage().contains("maxQuotaPerClient"));
    }

    @Test
    void updateRejectsShrinkingTheTotalAfterPublication() {
        Organizer organizer = this.organizer("shrink");
        Event event = this.draftEvent(organizer, "shrink", 100);
        EventTicketCategory category = this.attach(event, organizer, "Shrink", 10, 2);
        this.publish(event);

        UpdateTicketCategoryRequest request = new UpdateTicketCategoryRequest();
        request.setTotalQuantity(5);

        assertThrows(IllegalEventStateException.class,
                () -> this.service.update(organizer.getId(), event.getId(), category.getId(), request));
    }

    @Test
    void updateAcceptsGrowingTheTotalAfterPublication() throws ValidationException {
        Organizer organizer = this.organizer("grow");
        Event event = this.draftEvent(organizer, "grow", 100);
        EventTicketCategory category = this.attach(event, organizer, "Grow", 10, 2);
        this.publish(event);

        UpdateTicketCategoryRequest request = new UpdateTicketCategoryRequest();
        request.setTotalQuantity(20);

        EventTicketCategoryService.CategoryStock stock =
                this.service.update(organizer.getId(), event.getId(), category.getId(), request);

        assertEquals(20, stock.category().getTotalQuantity());
        assertEquals(20, stock.availableQuantity());
    }

    @Test
    void updateRejectsATotalBelowTheCommittedQuantity() {
        Organizer organizer = this.organizer("committed");
        Event event = this.draftEvent(organizer, "committed", 100);
        EventTicketCategory category = this.attach(event, organizer, "Committed", 10, 2);
        this.reservation(category, this.client("committed"), 5, ReservationStatus.PENDING_PAYMENT, null);

        UpdateTicketCategoryRequest request = new UpdateTicketCategoryRequest();
        request.setTotalQuantity(4);

        assertThrows(InsufficientStockException.class,
                () -> this.service.update(organizer.getId(), event.getId(), category.getId(), request));
    }

    @Test
    void updateRejectsCapacityOverflow() {
        Organizer organizer = this.organizer("updateCapacity");
        Event event = this.draftEvent(organizer, "updateCapacity", 10);
        EventTicketCategory category = this.attach(event, organizer, "Full", 10, 1);

        UpdateTicketCategoryRequest request = new UpdateTicketCategoryRequest();
        request.setTotalQuantity(15);

        assertThrows(ValidationException.class,
                () -> this.service.update(organizer.getId(), event.getId(), category.getId(), request));
    }

    @Test
    void updateRejectsAQuotaAboveTheNewTotal() {
        Organizer organizer = this.organizer("updateQuotaAbove");
        Event event = this.draftEvent(organizer, "updateQuotaAbove", 100);
        EventTicketCategory category = this.attach(event, organizer, "QuotaAbove", 10, 2);

        UpdateTicketCategoryRequest request = new UpdateTicketCategoryRequest();
        request.setMaxQuotaPerClient(50);

        assertThrows(ValidationException.class,
                () -> this.service.update(organizer.getId(), event.getId(), category.getId(), request));
    }

    @Test
    void updateReturnsTheRefreshedStockForADraft() throws ValidationException {
        Organizer organizer = this.organizer("updateDraft");
        Event event = this.draftEvent(organizer, "updateDraft", 100);
        EventTicketCategory category = this.attach(event, organizer, "Draft", 10, 2);

        UpdateTicketCategoryRequest request = new UpdateTicketCategoryRequest();
        request.setTotalQuantity(20);
        request.setMaxQuotaPerClient(4);

        EventTicketCategoryService.CategoryStock stock =
                this.service.update(organizer.getId(), event.getId(), category.getId(), request);

        assertEquals(20, stock.category().getTotalQuantity());
        assertEquals(4, stock.category().getMaxQuotaPerClient());
        assertEquals(20, stock.availableQuantity());
    }

    @Test
    void removeRejectsAPublishedEvent() {
        Organizer organizer = this.organizer("removePublished");
        Event event = this.draftEvent(organizer, "removePublished", 100);
        EventTicketCategory category = this.attach(event, organizer, "RemovePublished", 10, 2);
        this.publish(event);

        assertThrows(IllegalEventStateException.class,
                () -> this.service.remove(organizer.getId(), event.getId(), category.getId()));
    }

    @Test
    void removeRejectsACategoryThatHasReservationLines() {
        Organizer organizer = this.organizer("removeInUse");
        Event event = this.draftEvent(organizer, "removeInUse", 100);
        EventTicketCategory category = this.attach(event, organizer, "RemoveInUse", 10, 2);
        this.reservation(category, this.client("removeInUse"), 1, ReservationStatus.PENDING_PAYMENT, null);

        assertThrows(TicketCategoryInUseException.class,
                () -> this.service.remove(organizer.getId(), event.getId(), category.getId()));
    }

    @Test
    void removeDeletesADraftCategoryThatIsNotInUse() {
        Organizer organizer = this.organizer("remove");
        Event event = this.draftEvent(organizer, "remove", 100);
        EventTicketCategory category = this.attach(event, organizer, "Remove", 10, 2);

        this.service.remove(organizer.getId(), event.getId(), category.getId());

        assertFalse(this.eventTicketCategoryRepository.findByIdAndEventId(category.getId(), event.getId()).isPresent());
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

    private Event draftEvent(Organizer organizer, String label, int capacity) {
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

    private void publish(Event event) {
        event.transitionTo(EventStatus.PUBLISHED);
        this.eventRepository.save(event);
    }

    private AttachTicketCategoryRequest attachRequest(String name, int totalQuantity, int maxQuota) {
        AttachTicketCategoryRequest request = new AttachTicketCategoryRequest();
        request.setName(name);
        request.setUnitPrice(new BigDecimal("50.00"));
        request.setTotalQuantity(totalQuantity);
        request.setMaxQuotaPerClient(maxQuota);
        return request;
    }

    private EventTicketCategory attach(Event event, Organizer organizer, String name,
                                       int totalQuantity, int maxQuota) {
        try {
            EventTicketCategoryService.CategoryStock stock = this.service.attach(
                    organizer.getId(), event.getId(), this.attachRequest(name, totalQuantity, maxQuota));
            return stock.category();
        } catch (ValidationException failure) {
            throw new AssertionError("Fixture attach should have succeeded: " + failure.getMessage(), failure);
        }
    }

    private Reservation reservation(EventTicketCategory category, Client client, int quantity,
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
            this.paymentRepository.save(com.eventpro.entity.transactions.Payment.builder()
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
