package com.event.backend.common.time;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/** วันหยุดนักขัตฤกษ์ที่ไม่นับเป็นวันทำการ วันชดเชยเป็นแถวของมันเอง */
@Entity
@Table(name = "public_holiday")
@Getter
@Setter
@NoArgsConstructor
public class PublicHoliday {

    @Id
    @Column(name = "holiday_date")
    private LocalDate date;

    @Column(nullable = false, length = 100)
    private String name;
}
