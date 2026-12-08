package com.event.backend.modules.booth.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static com.event.backend.modules.booth.service.BoothFixture.assertFailure;
import static com.event.backend.modules.booth.service.BoothFixture.booth;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class BoothPositionTest {

    @Test
    void positionIsBothValuesOrNeither() {
        assertThatCode(() -> BoothPosition.requirePair(1, 2)).doesNotThrowAnyException();
        assertThatCode(() -> BoothPosition.requirePair(null, null)).doesNotThrowAnyException();
        assertFailure(() -> BoothPosition.requirePair(1, null), HttpStatus.BAD_REQUEST,
                "ตำแหน่งบูธต้องมีทั้ง posX และ posY");
        assertFailure(() -> BoothPosition.requirePair(null, 2), HttpStatus.BAD_REQUEST,
                "ตำแหน่งบูธต้องมีทั้ง posX และ posY");
    }

    @Test
    void changingEitherAxisOrRemovingThePositionIsAMove() {
        assertThat(BoothPosition.moves(booth(null, "A01", 1, 2), 9, 2)).isTrue();
        assertThat(BoothPosition.moves(booth(null, "A01", 1, 2), 1, 9)).isTrue();
        assertThat(BoothPosition.moves(booth(null, "A01", 1, 2), null, null)).isTrue();
        assertThat(BoothPosition.moves(booth(null, "A01", 1, 2), 1, 2)).isFalse();
    }

    @Test
    void firstPlacementIsNotAMove() {
        assertThat(BoothPosition.moves(booth(null, "A01", null, null), 1, 2)).isFalse();
    }
}
