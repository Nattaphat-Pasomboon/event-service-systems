package com.event.backend.common.storage;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class ImageFileTypeTest {

    @Test
    void detectsEveryAcceptedImageFromContent() {
        assertThat(ImageFileType.detect(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}))
                .contains(ImageFileType.JPG);
        assertThat(ImageFileType.detect(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}))
                .contains(ImageFileType.PNG);
        assertThat(ImageFileType.detect(ascii("RIFF1234WEBPVP8 "))).contains(ImageFileType.WEBP);
    }

    @Test
    void rejectsPdfAndOtherRiffContent() {
        assertThat(ImageFileType.detect(ascii("%PDF-1.7"))).isEmpty();
        assertThat(ImageFileType.detect(ascii("RIFF1234WAVEfmt "))).isEmpty();
        assertThat(ImageFileType.detect(ascii("RIFF"))).isEmpty();
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}
