package com.event.backend.common.storage;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UploadPolicyTest {

    private final MinioObjectStore store = mock(MinioObjectStore.class);
    private final Runnable write = mock(Runnable.class);

    @Test
    void readRejectsEmptyAndOversizedFile() {
        assertThatThrownBy(() -> UploadPolicy.read(new MockMultipartFile("file", new byte[0])))
                .hasMessage("ต้องแนบไฟล์");
        assertThatThrownBy(() -> UploadPolicy.read(new MockMultipartFile("file", new byte[10 * 1024 * 1024 + 1])))
                .hasMessage("ไฟล์ต้องมีขนาดไม่เกิน 10 MB");
        assertThat(UploadPolicy.read(new MockMultipartFile("file", new byte[10 * 1024 * 1024])))
                .hasSize(10 * 1024 * 1024);
    }

    @Test
    void readWithOwnLimitReportsThatLimit() {
        assertThatThrownBy(() -> UploadPolicy.read(new MockMultipartFile("file", new byte[5 * 1024 * 1024 + 1]), 5))
                .hasMessage("ไฟล์ต้องมีขนาดไม่เกิน 5 MB");
        assertThatThrownBy(() -> UploadPolicy.read(new MockMultipartFile("file", new byte[0]), 5))
                .hasMessage("ต้องแนบไฟล์");
        assertThat(UploadPolicy.read(new MockMultipartFile("file", new byte[5 * 1024 * 1024]), 5))
                .hasSize(5 * 1024 * 1024);
    }

    @Test
    void attachedAndExpiredFileDoNotCountAgainstTheLimit() {
        List<MinioObjectStore.StoredFile> storedList = IntStream.range(0, UploadPolicy.MAX_UNATTACHED + 1)
                .mapToObj(index -> stored("k" + index, index == 0 ? 25 : 1))
                .toList();
        when(store.list("p/")).thenReturn(storedList);

        UploadPolicy.storeWithinLimit(store, "p/", () -> List.of("k1"), "new", write, java.time.Clock.systemUTC());

        verify(write).run();
    }

    @Test
    void fileWrittenPastTheLimitByParallelUploadIsRemoved() {
        List<MinioObjectStore.StoredFile> almost = IntStream.range(0, UploadPolicy.MAX_UNATTACHED - 1)
                .mapToObj(index -> stored("k" + index, 1)).toList();
        List<MinioObjectStore.StoredFile> over = IntStream.range(0, UploadPolicy.MAX_UNATTACHED + 1)
                .mapToObj(index -> stored("k" + index, 1)).toList();
        when(store.list("p/")).thenReturn(almost, over);

        assertThatThrownBy(() -> UploadPolicy.storeWithinLimit(store, "p/", List::of, "new", write, java.time.Clock.systemUTC()))
                .hasMessage("อัปโหลดไฟล์ครบจำนวนแล้ว กรุณาลองใหม่ภายหลัง");
        verify(store).delete("new");
    }

    private static MinioObjectStore.StoredFile stored(String key, int ageHour) {
        return new MinioObjectStore.StoredFile(key, Instant.now().minus(ageHour, ChronoUnit.HOURS));
    }
}
