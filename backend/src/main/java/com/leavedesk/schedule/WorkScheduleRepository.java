package com.leavedesk.schedule;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkScheduleRepository extends JpaRepository<WorkSchedule, Long> {

    Optional<WorkSchedule> findByIsDefaultTrue();
}
