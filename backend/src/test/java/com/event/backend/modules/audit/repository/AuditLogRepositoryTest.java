package com.event.backend.modules.audit.repository;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class AuditLogRepositoryTest {

    @Test
    void exposesOnlyInsertAndRead() {
        assertThat(Arrays.stream(AuditLogRepository.class.getMethods()).map(Method::getName))
                .containsExactlyInAnyOrder("save", "search", "findByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc");
    }
}
