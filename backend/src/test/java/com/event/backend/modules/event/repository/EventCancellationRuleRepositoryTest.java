package com.event.backend.modules.event.repository;

import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventCancellationRule;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class EventCancellationRuleRepositoryTest {

    @Autowired
    EntityManager entityManager;
    @Autowired
    EventCancellationRuleRepository repository;

    @Test
    void ruleCanBeReplacedWithTheSameDayInOneTransaction() {
        Event event = event("T-1");
        Event other = event("T-2");
        rule(event, 14, 100);
        rule(other, 14, 100);
        repository.flush();

        repository.deleteByEventId(event.getId());
        rule(event, 14, 80);
        repository.flush();
        entityManager.clear();

        assertThat(repository.findByEvent_IdOrderByDaysBeforeDesc(event.getId()))
                .extracting(EventCancellationRule::getRefundPercent).containsExactly(80);
        assertThat(repository.findByEvent_IdOrderByDaysBeforeDesc(other.getId())).hasSize(1);
    }

    private Event event(String code) {
        Event event = new Event();
        event.setCode(code);
        entityManager.persist(event);
        return event;
    }

    private void rule(Event event, int daysBefore, int refundPercent) {
        EventCancellationRule rule = new EventCancellationRule();
        rule.setEvent(event);
        rule.setDaysBefore(daysBefore);
        rule.setRefundPercent(refundPercent);
        repository.save(rule);
    }
}
