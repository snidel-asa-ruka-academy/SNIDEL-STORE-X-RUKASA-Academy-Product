package com.snidel.store.identity.service;

import com.snidel.store.shared.config.StaffJwtProperties;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class TotpServiceTest {

    private static final Instant T0 = Instant.parse("2026-12-21T00:00:00Z");
    private static final String SECRET = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP";

    private static TotpService serviceAt(Instant instant) {
        StaffJwtProperties props = new StaffJwtProperties(
                "0123456789abcdef0123456789abcdef", 12L);
        return new TotpService(props, Clock.fixed(instant, ZoneOffset.UTC));
    }

    @Test
    void base32RoundTripPreservesBytes() {
        byte[] original = "snidel-totp-secret-20".getBytes(StandardCharsets.UTF_8);
        String encoded = TotpService.encodeBase32(original);

        assertThat(encoded).matches("[A-Z2-7]+");
        assertThat(TotpService.decodeBase32(encoded)).isEqualTo(original);
    }

    @Test
    void generatedSecretIsValidBase32AndRoundTrips() {
        TotpService service = serviceAt(T0);
        String secret = service.generateBase32Secret();

        assertThat(secret).matches("[A-Z2-7]+");
        assertThat(TotpService.decodeBase32(secret)).hasSize(20);
    }

    @Test
    void verifyCodeAcceptsCurrentStep() {
        TotpService service = serviceAt(T0);
        String code = service.computeCurrentCode(SECRET);

        assertThat(code).hasSize(6).containsOnlyDigits();
        assertThat(service.verifyCode(SECRET, code)).isTrue();
    }

    @Test
    void verifyCodeRejectsWrongCode() {
        TotpService service = serviceAt(T0);
        String current = service.computeCurrentCode(SECRET);
        String wrong = nextDifferentCode(service, current);

        assertThat(service.verifyCode(SECRET, wrong)).isFalse();
    }

    @Test
    void verifyCodeRejectsInvalidFormat() {
        TotpService service = serviceAt(T0);

        assertThat(service.verifyCode(SECRET, "12345")).isFalse();
        assertThat(service.verifyCode(SECRET, "1234567")).isFalse();
        assertThat(service.verifyCode(SECRET, "abcdef")).isFalse();
        assertThat(service.verifyCode(SECRET, null)).isFalse();
        assertThat(service.verifyCode(SECRET, "12 456")).isFalse();
        assertThat(service.verifyCode("", "123456")).isFalse();
        assertThat(service.verifyCode("not-base32!!", "123456")).isFalse();
    }

    @Test
    void verifyCodeAcceptsAdjacentStepsWithinSkew() {
        TotpService base = serviceAt(T0);
        String previousStepCode = base.computeCurrentCode(SECRET);

        TotpService nextStep = serviceAt(T0.plusSeconds(30));
        assertThat(nextStep.verifyCode(SECRET, previousStepCode)).isTrue();
    }

    @Test
    void encryptDecryptRoundTrip() {
        TotpService service = serviceAt(T0);

        String encrypted = service.encryptSecret(SECRET);
        String decrypted = service.decryptSecret(encrypted);

        assertThat(decrypted).isEqualTo(SECRET);
        assertThat(encrypted).isNotEqualTo(SECRET);
    }

    @Test
    void encryptionUsesFreshIvEachTime() {
        TotpService service = serviceAt(T0);

        String first = service.encryptSecret(SECRET);
        String second = service.encryptSecret(SECRET);

        assertThat(first).isNotEqualTo(second);
        assertThat(service.decryptSecret(first)).isEqualTo(SECRET);
        assertThat(service.decryptSecret(second)).isEqualTo(SECRET);
    }

    @Test
    void buildOtpAuthUriHasExpectedFormat() {
        TotpService service = serviceAt(T0);

        String uri = service.buildOtpAuthUri("admin@snidel.vn", SECRET);

        assertThat(uri).startsWith("otpauth://totp/");
        assertThat(uri).contains("secret=" + SECRET);
        assertThat(uri).contains("issuer=SNIDEL-ASA-RUKA-Admin");
        assertThat(uri).contains("digits=6");
        assertThat(uri).contains("period=30");
        assertThat(uri).contains("admin%40snidel.vn");
    }

    private static String nextDifferentCode(TotpService service, String current) {
        String candidate = "000000";
        while (candidate.equals(current)) {
            candidate = String.format("%06d", (Integer.parseInt(candidate) + 1) % 1_000_000);
        }
        // Guard against rare collision with adjacent skew windows.
        TotpService previous = serviceAt(T0.minusSeconds(30));
        TotpService next = serviceAt(T0.plusSeconds(30));
        if (previous.verifyCode(SECRET, candidate) || next.verifyCode(SECRET, candidate)) {
            return nextDifferentCode(service, candidate);
        }
        return candidate;
    }
}
