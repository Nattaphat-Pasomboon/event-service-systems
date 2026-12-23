package com.event.backend.modules.event.service;

import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventLifecycleJobTest {

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final EventLifecycleService lifecycleService = mock(EventLifecycleService.class);
    private final EventLifecycleJob job = new EventLifecycleJob(eventRepository, lifecycleService, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));
    private final LocalDate today = LocalDate.of(2026, 12, 20);

    @Test
    void closesStartedEventsThenCompletesEndedOnes() {
        UUID starting = UUID.randomUUID();
        UUID ended = UUID.randomUUID();
        when(eventRepository.findIdByStatusAndStartDateLessThanEqual(Event.Status.OPEN, today))
                .thenReturn(List.of(starting));
        when(eventRepository.findIdByStatusAndEndDateLessThan(Event.Status.CLOSED, today))
                .thenReturn(List.of(ended));

        job.advance(today);

        var order = inOrder(lifecycleService);
        order.verify(lifecycleService).autoClose(starting, today);
        order.verify(lifecycleService).autoComplete(ended, today);
    }

    @Test
    void oneFailingEventDoesNotStopTheOthers() {
        UUID broken = UUID.randomUUID();
        UUID fine = UUID.randomUUID();
        when(eventRepository.findIdByStatusAndStartDateLessThanEqual(Event.Status.OPEN, today))
                .thenReturn(List.of(broken, fine));
        doThrow(new IllegalStateException("db")).when(lifecycleService).autoClose(broken, today);

        job.advance(today);

        verify(lifecycleService).autoClose(fine, today);
    }
}
