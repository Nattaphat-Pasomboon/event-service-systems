package com.event.backend.common.storage;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentFileTypeTest {

    @Test
    void detectReadsTheSignatureOfEachAcceptedType() {
        assertThat(DocumentFileType.detect(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}))
                .contains(DocumentFileType.JPG);
        assertThat(DocumentFileType.detect(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}))
                .contains(DocumentFileType.PNG);
        assertThat(DocumentFileType.detect("%PDF-1.7".getBytes(StandardCharsets.US_ASCII)))
                .contains(DocumentFileType.PDF);
    }

    @Test
    void detectRejectsOtherAndTruncatedContent() {
        assertThat(DocumentFileType.detect("<html>".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(DocumentFileType.detect(new byte[]{(byte) 0xFF, (byte) 0xD8})).isEmpty();
        assertThat(DocumentFileType.detect(new byte[0])).isEmpty();
    }
}
