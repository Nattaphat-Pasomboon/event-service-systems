package com.event.backend.modules.checkin.service;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CheckinTokenTest {

    @Test
    void tokenIsLongUrlSafeAndDifferentEveryTime() {
        Set<String> seen = new HashSet<>();
        for (int index = 0; index < 200; index++) {
            String token = CheckinToken.generate();
            assertThat(token).hasSize(43).matches("[A-Za-z0-9_-]+");
            seen.add(token);
        }
        assertThat(seen).hasSize(200);
    }

    @Test
    void hashIsStableSha256HexAndNeverTheToken() {
        assertThat(CheckinToken.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        String token = CheckinToken.generate();
        assertThat(CheckinToken.hash(token)).hasSize(64).isEqualTo(CheckinToken.hash(token)).isNotEqualTo(token);
        assertThat(CheckinToken.hash(token)).isNotEqualTo(CheckinToken.hash(CheckinToken.generate()));
    }
}
