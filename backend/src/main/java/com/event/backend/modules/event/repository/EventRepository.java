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

    @Query("select e.imageKey from Event e where e.organizer.id = :organizerId and e.imageKey is not null")
    List<String> findImageKeyByOrganizerId(@Param("organizerId") UUID organizerId);

    @Query("select e.imageKey from Event e where e.imageKey is not null")
    List<String> findImageKey();
}
