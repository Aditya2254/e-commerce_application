package com.aditya2254.ecommerceapp.productservice.repositories;

import com.aditya2254.ecommerceapp.productservice.entity.OrderReservation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OrderReservationRepository extends JpaRepository<OrderReservation, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select reservation from OrderReservation reservation where reservation.orderId = :orderId")
    Optional<OrderReservation> findByOrderIdForUpdate(@Param("orderId") Long orderId);
}
