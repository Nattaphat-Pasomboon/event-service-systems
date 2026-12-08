package com.event.backend.modules.admin.repository;

import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.event.entity.Event;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class EventReviewRepositoryTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 12, 1, 8, 0);

    @Autowired
    EntityManager entityManager;
    @Autowired
    EventReviewRepository repository;

    @Test
    void reviewOfRequestedEventComesOldestFirst() {
        Event wanted = event();
        Event also = event();
        EventReview newer = review(wanted, 2);
        EventReview older = review(wanted, 1);
        EventReview other = review(also, 3);
        review(event(), 4);
        entityManager.flush();

        assertThat(repository.findByEvent_IdInOrderBySubmittedAtAscIdAsc(List.of(wanted.getId(), also.getId())))
                .containsExactly(older, newer, other);
        assertThat(repository.findByEvent_IdInOrderBySubmittedAtAscIdAsc(List.of())).isEmpty();
    }

    private Event event() {
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        entityManager.persist(event);
        return event;
    }

    private EventReview review(Event event, int day) {
        EventReview review = new EventReview();
        review.setEvent(event);
        review.setSubmittedAt(BASE.plusDays(day));
        review.setReviewDueAt(BASE.plusDays(day + 3L));
        entityManager.persist(review);
        return review;
    }
}
