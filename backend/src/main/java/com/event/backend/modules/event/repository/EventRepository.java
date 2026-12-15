package com.event.backend.modules.event.repository;

import com.event.backend.modules.event.entity.Event;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventRepository extends JpaRepository<Event, UUID> {

    @EntityGraph(attributePaths = "organizer")
    Optional<Event> findWithOrganizerById(UUID id);

    /** Event ใหม่สุดก่อน เรียงตามความยาวรหัสด้วย ไม่ให้ EV-9999 มาก่อน EV-10000 */
    @Query("select e from Event e where e.organizer.id = :organizerId order by length(e.code) desc, e.code desc")
    Page<Event> findPageByOrganizerId(@Param("organizerId") UUID organizerId, Pageable pageable);

    /** ล็อกแถว Event กันตัดสินหรือส่งตรวจซ้อนกัน */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Event e where e.id = :id")
    Optional<Event> findByIdForUpdate(@Param("id") UUID id);

    /** เลขท้ายสูงสุดของรหัส EV-xxxx ที่ใช้ไปแล้ว ยังไม่มี Event เลยได้ 0 */
    @Query(value = "select coalesce(max(cast(substring(code, 4) as unsigned)), 0) from event "
            + "where code like 'EV-%'", nativeQuery = true)
    long findLastCodeNumber();

    @Query("select e.id from Event e where e.status = :status and e.startDate <= :date order by e.startDate, e.id")
    List<UUID> findIdByStatusAndStartDateLessThanEqual(@Param("status") Event.Status status,
                                                       @Param("date") LocalDate date);

    @Query("select e.id from Event e where e.status = :status and e.endDate < :date order by e.endDate, e.id")
    List<UUID> findIdByStatusAndEndDateLessThan(@Param("status") Event.Status status,
                                                @Param("date") LocalDate date);

    @Query("select e.imageKey from Event e where e.organizer.id = :organizerId and e.imageKey is not null")
    List<String> findImageKeyByOrganizerId(@Param("organizerId") UUID organizerId);

    @Query("select e.imageKey from Event e where e.imageKey is not null")
    List<String> findImageKey();

    /** Event ที่เปิดรับจอง: อนุมัติแล้ว ยังไม่จบ และผู้จัดงานไม่ถูกระงับ เงื่อนไขที่เป็น null คือไม่กรอง */
    @Query("""
            select e from Event e
            where e.status = com.event.backend.modules.event.entity.Event$Status.OPEN
              and e.organizer.status = com.event.backend.modules.user.entity.UserAccount$Status.ACTIVE
              and e.endDate >= :today
              and (:keyword is null or locate(lower(:keyword), lower(e.name)) > 0
                   or locate(lower(:keyword), lower(e.location)) > 0)
              and (:date is null or (e.startDate <= :date and e.endDate >= :date))
              and (:category is null or e.category = :category)
            order by e.startDate, length(e.code), e.code
            """)
    Page<Event> findBookable(@Param("keyword") String keyword, @Param("date") LocalDate date,
                             @Param("category") String category, @Param("today") LocalDate today,
                             Pageable pageable);
}
