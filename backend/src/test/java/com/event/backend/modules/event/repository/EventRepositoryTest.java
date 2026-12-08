package com.event.backend.modules.event.repository;

import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class EventRepositoryTest {

    @Autowired
    EntityManager entityManager;
    @Autowired
    EventRepository repository;

    @Test
    void lastCodeNumberComparesAsNumber() {
        // จำนวนหลักต่างกัน ถ้าเรียงแบบข้อความ 99999999 จะมาก่อน 100000000 และได้คำตอบผิด
        event(account(), "EV-99999999", null);
        event(account(), "EV-100000000", null);
        entityManager.flush();

        assertThat(repository.findLastCodeNumber()).isEqualTo(100_000_000L);
    }

    @Test
    void imageKeyIsListedPerOrganizerWithoutNull() {
        UserAccount organizer = account();
        event(organizer, "T-1", "image-1");
        event(organizer, "T-2", null);
        event(account(), "T-3", "image-3");
        entityManager.flush();

        assertThat(repository.findImageKeyByOrganizerId(organizer.getId())).containsExactly("image-1");
        assertThat(repository.findImageKey()).contains("image-1", "image-3").doesNotContainNull();
    }

    private UserAccount account() {
        UserAccount account = new UserAccount();
        account.setEmail(UUID.randomUUID() + "@example.com");
        account.setRole(UserAccount.Role.ORGANIZER);
        account.setPasswordHash("unused");
        account.setDisplayName("repository test");
        account.setCreatedAt(LocalDateTime.of(2026, 12, 1, 8, 0));
        entityManager.persist(account);
        return account;
    }

    private void event(UserAccount organizer, String code, String imageKey) {
        Event event = new Event();
        event.setCode(code);
        event.setOrganizer(organizer);
        event.setImageKey(imageKey);
        entityManager.persist(event);
    }
}
