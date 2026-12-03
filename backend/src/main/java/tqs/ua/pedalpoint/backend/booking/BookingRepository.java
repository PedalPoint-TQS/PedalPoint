package tqs.ua.pedalpoint.backend.booking;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import tqs.ua.pedalpoint.backend.bike.BikeType;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    long countByUserEmailAndStatus(String userEmail, BookingStatus status);

    List<Booking> findByUserEmailOrderByStartAtAsc(String userEmail);

    /** The user's confirmed booking that has this e-bike assigned, if any. */
    Optional<Booking> findByUserEmailAndStatusAndAssignedBikeId(String userEmail, BookingStatus status, Long bikeId);

    /** Bookings in this status that started before {@code instant}. */
    List<Booking> findByStatusAndStartAtBefore(BookingStatus status, Instant instant);

    /** Bookings in this status, without an e-bike yet, that start at or before {@code instant}. */
    List<Booking> findByStatusAndAssignedBikeIsNullAndStartAtLessThanEqual(BookingStatus status, Instant instant);

    /** Bookings at the hub, for the type and in the status, whose period overlaps [startAt, endAt[. */
    @Query("""
            select count(b) from Booking b
            where b.hub.id = :hubId and b.bikeType = :type and b.status = :status
              and b.startAt < :endAt and :startAt < b.endAt""")
    long countOverlapping(@Param("hubId") Long hubId, @Param("type") BikeType type,
            @Param("status") BookingStatus status, @Param("startAt") Instant startAt, @Param("endAt") Instant endAt);
}
