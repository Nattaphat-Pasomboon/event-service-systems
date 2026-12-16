package com.event.backend.common.time;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;

public interface PublicHolidayRepository extends JpaRepository<PublicHoliday, LocalDate> {
}
