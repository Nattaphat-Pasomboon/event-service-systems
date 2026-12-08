package com.event.backend.modules.refund.controller;

import com.event.backend.modules.auth.service.JwtService;
import com.event.backend.modules.refund.service.RefundSlipService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import jakarta.servlet.MultipartConfigElement;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** ต้องเปิดเซิร์ฟเวอร์จริง เพราะ MockMvc ไม่บังคับเพดาน multipart และไม่ตัด connection แบบ Tomcat */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.jwt.secret=test-secret-key-that-is-at-least-32-bytes",
        "app.file-encryption.key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="})
class RefundSlipUploadLimitTest {

    @LocalServerPort
    int port;

    @Autowired
    JwtService jwtService;

    @MockitoBean
    UserAccountRepository userAccountRepository;

    @MockitoBean
    RefundSlipService refundSlipService;

    @Test
    void oversizedFileGetsReadableErrorInsteadOfDroppedConnection() throws Exception {
        UserAccount organizer = new UserAccount();
        organizer.setId(UUID.randomUUID());
        organizer.setRole(UserAccount.Role.ORGANIZER);
        organizer.setStatus(UserAccount.Status.ACTIVE);
        when(userAccountRepository.findById(organizer.getId())).thenReturn(Optional.of(organizer));

        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--edge\r\nContent-Disposition: form-data; name=\"file\"; filename=\"slip.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        body.write(new byte[20 * 1024 * 1024]);
        body.write("\r\n--edge--\r\n".getBytes(StandardCharsets.US_ASCII));

        HttpRequest request = HttpRequest
                .newBuilder(URI.create("http://localhost:" + port + "/disputes/" + UUID.randomUUID() + "/refund-slip"))
                .header("Authorization", "Bearer " + jwtService.issue(organizer))
                .header("Content-Type", "multipart/form-data; boundary=edge")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        try (HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()) {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            assertThat(response.statusCode()).isEqualTo(400);
            assertThat(response.body()).contains("ไฟล์มีขนาดใหญ่เกินกำหนด");
        }
        verifyNoInteractions(refundSlipService);
    }

    /** เพดานพักในหน่วยความจำต้องครอบทั้ง request ไม่เช่นนั้น Tomcat เขียนไฟล์ลงดิสก์แบบไม่เข้ารหัส */
    @Test
    void uploadIsNeverSpooledToDisk(@Autowired MultipartConfigElement multipart) {
        assertThat((long) multipart.getFileSizeThreshold()).isGreaterThanOrEqualTo(multipart.getMaxRequestSize());
    }
}
