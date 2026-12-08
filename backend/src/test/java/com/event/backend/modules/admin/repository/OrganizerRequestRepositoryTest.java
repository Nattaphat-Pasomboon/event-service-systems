package com.event.backend.modules.admin.repository;

import com.event.backend.modules.admin.entity.OrganizerRequest;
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
class OrganizerRequestRepositoryTest {

    @Autowired
    EntityManager entityManager;
    @Autowired
    OrganizerRequestRepository repository;

    @Test
    void latestRequestIsTheNewestSubmissionOfThatUser() {
        UserAccount applicant = account();
        LocalDateTime first = LocalDateTime.of(2026, 12, 1, 9, 0);
        // รหัสและลำดับการบันทึกกลับด้านกับเวลายื่น ให้เวลายื่นเป็นตัวตัดสินอย่างเดียว
        OrganizerRequest resubmitted = request(applicant, "T-1", first.plusDays(1));
        request(applicant, "T-2", first);
        request(account(), "T-3", first.plusDays(2));
        entityManager.flush();
        entityManager.clear();

        assertThat(repository.findFirstByUser_IdOrderBySubmittedAtDescCodeDesc(applicant.getId()))
                .map(OrganizerRequest::getId)
                .contains(resubmitted.getId());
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

    private OrganizerRequest request(UserAccount applicant, String code, LocalDateTime submittedAt) {
        OrganizerRequest request = new OrganizerRequest();
        request.setCode(code);
        request.setUser(applicant);
        request.setContactName("name");
        request.setContactEmail("contact@example.com");
        request.setContactPhone("0812345678");
        request.setBusinessName("business");
        request.setBusinessType("type");
        request.setBusinessAddress("address");
        request.setSubmittedAt(submittedAt);
        request.setReviewDueAt(submittedAt.plusDays(3));
        entityManager.persist(request);
        return request;
    }
}
