package com.tripsync.settlement.repository;

import com.tripsync.settlement.entity.Settlement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SettlementRepository extends JpaRepository<Settlement,Long> {
    List<Settlement> findByTripId(Long tripId);
    List<Settlement> findByTripIdOrderBySettleAtDesc(Long tripId);
    List<Settlement> findByTripIdAndPayerId(Long tripId,Long payerId);
    List<Settlement> findByTripIdAndPayeeId(Long tripId,Long payeeId);
    Optional<Settlement> findByIdAndTripId(Long id, Long tripId);

    @Modifying
    @Query("delete from Settlement s where s.trip.id = :tripId")
    void deleteByTripId(@Param("tripId") Long tripId);
}
