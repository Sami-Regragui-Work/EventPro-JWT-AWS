package com.eventpro.service;

import com.eventpro.domain.enums.EventStatus;
import com.eventpro.domain.enums.ReservationStatus;
import com.eventpro.entity.reservations.Reservation;
import com.eventpro.repository.EventRepository;
import com.eventpro.repository.ReservationLineRepository;
import com.eventpro.repository.ReservationRepository;
import com.eventpro.repository.TicketRepository;
import com.eventpro.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {
    private final ReservationLineRepository reservationLineRepository;
    private final ReservationRepository reservationRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final TicketRepository ticketRepository;

    public List<EventSalesSummary> organizerSales(Long ownerId) {
        return this.reservationLineRepository.sumSalesByOwnerId(ownerId).stream()
                .map(salesSum -> new DashboardService.EventSalesSummary(
                        salesSum.getEventId(),
                        salesSum.getTitle(),
                        salesSum.getTicketsSold(),
                        salesSum.getRevenue()))
                .toList();
    }

    public Page<Reservation> reservationHistory(Pageable pageable) {
        return this.reservationRepository.findAll(pageable);
    }

    public AdminOverview adminOverview() {
        return new AdminOverview(
                this.userRepository.count(),
                this.eventRepository.count(),
                this.eventRepository.countByStatus(EventStatus.PUBLISHED),
                this.reservationRepository.count(),
                this.reservationRepository.countByStatus(ReservationStatus.CONFIRMED),
                this.ticketRepository.count());
    }

    public record EventSalesSummary(Long eventId, String title, long ticketsSold, BigDecimal revenue) {}

    public record AdminOverview(long users, long events, long publishedEvents, long reservations,
                                long confirmedReservations, long ticketsIssued) {}
}
