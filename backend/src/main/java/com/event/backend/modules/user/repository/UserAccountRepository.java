package com.event.backend.modules.user.repository;

import com.event.backend.modules.user.entity.UserAccount;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

    Optional<UserAccount> findByEmail(String email);

    boolean existsByEmail(String email);

    List<UserAccount> findByRole(UserAccount.Role role);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserAccount u where u.id = :id")
    Optional<UserAccount> findByIdForUpdate(@Param("id") UUID id);

    /**
     * ค้นหาบัญชีตามคำค้น (อีเมลหรือชื่อ) role status และ organizerStatus ค่าที่เป็น null คือไม่กรอง
     * pattern ต้องเป็นตัวพิมพ์เล็กในรูป %คำค้น% และ escape ตัว ! % _ ด้วย ! มาแล้ว
     */
    @Query("""
            select u from UserAccount u
            where (:role is null or u.role = :role)
              and (:status is null or u.status = :status)
              and (:organizerStatus is null or u.organizerStatus = :organizerStatus)
              and (:pattern is null or lower(u.email) like :pattern escape '!'
                   or lower(u.displayName) like :pattern escape '!')
            """)
    Page<UserAccount> search(@Param("role") UserAccount.Role role, @Param("status") UserAccount.Status status,
                             @Param("organizerStatus") UserAccount.OrganizerStatus organizerStatus,
                             @Param("pattern") String pattern, Pageable pageable);
}
