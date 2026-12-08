package com.event.backend.common.storage;

import org.junit.jupiter.api.Test;

import javax.crypto.AEADBadTagException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileCipherTest {

    private final FileCipher cipher = new FileCipher("MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
    private final byte[] plain = "%PDF-1.7 เลขบัตรประชาชน".getBytes(StandardCharsets.UTF_8);

    @Test
    void decryptReturnsWhatWasEncryptedAndCipherTextHidesIt() throws Exception {
        byte[] sealed = cipher.encrypt(plain, "organizer/a/1.pdf");

        assertThat(sealed).hasSize(12 + plain.length + 16);
        assertThat(new String(sealed, StandardCharsets.ISO_8859_1)).doesNotContain("%PDF-");
        assertThat(cipher.decrypt(sealed, "organizer/a/1.pdf")).isEqualTo(plain);
    }

    @Test
    void encryptUsesANewIvEveryTime() {
        assertThat(cipher.encrypt(plain, "k")).isNotEqualTo(cipher.encrypt(plain, "k"));
    }

    @Test
    void decryptRejectsContentMovedToAnotherKeyOrTampered() {
        byte[] sealed = cipher.encrypt(plain, "organizer/a/1.pdf");

        assertThatThrownBy(() -> cipher.decrypt(sealed, "organizer/b/1.pdf"))
                .isInstanceOf(AEADBadTagException.class);
        sealed[sealed.length - 1] ^= 1;
        assertThatThrownBy(() -> cipher.decrypt(sealed, "organizer/a/1.pdf"))
                .isInstanceOf(AEADBadTagException.class);
    }

    @Test
    void decryptRejectsContentThatWasNeverEncrypted() {
        assertThatThrownBy(() -> cipher.decrypt(new byte[5], "k"))
                .isInstanceOf(GeneralSecurityException.class)
                .hasMessage("content is too short to be encrypted");
    }

    @Test
    void constructorRejectsKeyThatIsNot32Byte() {
        assertThatThrownBy(() -> new FileCipher("c2hvcnQ="))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("FILE_ENCRYPTION_KEY ต้องเป็น base64 ของคีย์ 32 byte");
    }
}
