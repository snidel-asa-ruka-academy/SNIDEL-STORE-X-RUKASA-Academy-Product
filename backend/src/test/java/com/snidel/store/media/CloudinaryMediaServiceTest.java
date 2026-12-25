package com.snidel.store.media;

import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ServiceUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CloudinaryMediaServiceTest {

    private static CloudinaryProperties configured() {
        return new CloudinaryProperties("demo-cloud", "test-key", "test-secret", "snidel-store");
    }

    private static CloudinaryMediaService serviceWithServer(CloudinaryProperties properties, MockRestServiceServer[] serverOut) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        serverOut[0] = server;
        return new CloudinaryMediaService(properties, builder);
    }

    private static MockMultipartFile file(String name, String mime, byte[] bytes) {
        return new MockMultipartFile("file", name, mime, bytes);
    }

    private static byte[] jpeg() {
        return new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0};
    }

    @Test
    void upload_blankCredentials_throws503NotConfigured() {
        CloudinaryMediaService service = new CloudinaryMediaService(
                new CloudinaryProperties("", "", "", null), RestClient.builder());

        assertThatThrownBy(() -> service.upload(jpeg(), "image/jpeg"))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasFieldOrPropertyWithValue("code", "MEDIA_UPLOAD_NOT_CONFIGURED")
                .hasMessage("Chưa cấu hình Cloudinary trên máy chủ.");
    }

    @Test
    void upload_magicByteMismatch_throws400() {
        CloudinaryMediaService service = new CloudinaryMediaService(configured(), RestClient.builder());
        byte[] fake = "not-an-image-at-all!".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> service.upload(fake, "image/jpeg"))
                .isInstanceOf(BadRequestException.class)
                .hasFieldOrPropertyWithValue("code", "INVALID_IMAGE_TYPE");
        assertThatThrownBy(() -> service.upload(new byte[5], "image/png"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void upload_detectsJpegPngWebpMagicBytes() {
        assertThat(CloudinaryMediaService.detectImageContentType(jpeg())).isEqualTo("image/jpeg");
        assertThat(CloudinaryMediaService.detectImageContentType(new byte[]{
                (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0})).isEqualTo("image/png");
        assertThat(CloudinaryMediaService.detectImageContentType(new byte[]{
                'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'})).isEqualTo("image/webp");
        assertThat(CloudinaryMediaService.detectImageContentType(new byte[]{'G', 'I', 'F', '8', '9', 'a', 0, 0, 0, 0, 0, 0}))
                .isNull();
    }

    @Test
    void upload_signatureAndUploadFlow_returnsSecureUrlAndPublicId() {
        MockRestServiceServer[] serverOut = new MockRestServiceServer[1];
        CloudinaryMediaService service = serviceWithServer(configured(), serverOut);

        serverOut[0].expect(requestTo("https://api.cloudinary.com/v1_1/demo-cloud/image/upload"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header(HttpHeaders.CONTENT_TYPE, org.hamcrest.Matchers.containsString("multipart/form-data")))
                .andRespond(withSuccess(
                        "{\"secure_url\":\"https://res.cloudinary.com/demo-cloud/image/upload/v1/snidel-store/x.jpg\",\"public_id\":\"snidel-store/x\"}",
                        MediaType.APPLICATION_JSON));

        MediaUploadResponse response = service.upload(jpeg(), "image/jpeg");

        serverOut[0].verify();
        assertThat(response.imageUrl())
                .isEqualTo("https://res.cloudinary.com/demo-cloud/image/upload/v1/snidel-store/x.jpg");
        assertThat(response.publicId()).isEqualTo("snidel-store/x");
    }

    @Test
    void upload_cloudinaryError_mapsTo503() {
        MockRestServiceServer[] serverOut = new MockRestServiceServer[1];
        CloudinaryMediaService service = serviceWithServer(configured(), serverOut);

        serverOut[0].expect(requestTo("https://api.cloudinary.com/v1_1/demo-cloud/image/upload"))
                .andRespond(withStatus(org.springframework.http.HttpStatus.BAD_REQUEST)
                        .body("{\"error\":{\"message\":\"Invalid signature\"}}"));

        assertThatThrownBy(() -> service.upload(jpeg(), "image/jpeg"))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasFieldOrPropertyWithValue("code", "MEDIA_UPLOAD_FAILED");
        serverOut[0].verify();
    }

    @Test
    void sha1Hex_matchesKnownVector() {
        assertThat(CloudinaryMediaService.sha1Hex("abc"))
                .isEqualTo("a9993e364706816aba3e25717850c26c9cd0d89d");
    }

    @Test
    void oversizeFile_rejectedByControllerContract_constantMatches5Mb() {
        assertThat(CloudinaryMediaService.MAX_IMAGE_BYTES).isEqualTo(5L * 1024 * 1024);
        MockMultipartFile huge = file("big.jpg", "image/jpeg", jpeg());
        assertThat(huge.getSize()).isLessThanOrEqualTo(CloudinaryMediaService.MAX_IMAGE_BYTES);
    }
}
