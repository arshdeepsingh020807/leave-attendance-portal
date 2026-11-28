package com.leavedesk.holiday;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface HolidayRepository extends JpaRepository<Holiday, Long> {

    List<Holiday> findByDateBetweenOrderByDate(LocalDate from, LocalDate to);

    Optional<Holiday> findByDate(LocalDate date);

    boolean existsByDate(LocalDate date);
}
