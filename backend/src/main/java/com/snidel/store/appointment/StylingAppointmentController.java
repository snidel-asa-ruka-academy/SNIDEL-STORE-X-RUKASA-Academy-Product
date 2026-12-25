package com.snidel.store.appointment;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * F10 — Private Styling Appointment (Clienteling 1-1).
 */
@RestController
@RequiredArgsConstructor
public class StylingAppointmentController {

    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcClient jdbcClient;
    private final IdentityApi identityApi;

    @GetMapping("/api/v1/styling-appointments/slots")
    public List<String> availableSlots(@RequestParam LocalDate date, @RequestParam(defaultValue = "ONLINE") String mode) {
        return List.of("10:00", "11:00", "13:30", "14:30", "15:30", "16:30", "17:30", "18:30")
                .stream().map(t -> date + "T" + t + ":00+07:00").toList();
    }

    @PostMapping("/api/v1/styling-appointments")
    @Transactional
    public Map<String, Object> book(@AuthenticationPrincipal Jwt jwt, @RequestBody BookRequest req) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        if (req == null || req.scheduledAt() == null) {
            throw new BadRequestException("SCHEDULE_REQUIRED", "Vui lòng chọn thời gian tư vấn.", "scheduledAt");
        }
        Long activeCount = jdbcClient.sql("""
                SELECT COUNT(*) FROM styling_appointments
                WHERE user_id = :uid AND status IN ('REQUESTED', 'CONFIRMED')
                """).param("uid", user.id()).query(Long.class).single();
        if (activeCount != null && activeCount >= 2) {
            throw new ConflictException("TOO_MANY_ACTIVE_APPOINTMENTS", "Bạn đang có tối đa 2 lịch tư vấn chờ thực hiện.");
        }
        String mode = "BOUTIQUE".equalsIgnoreCase(req.mode()) ? "BOUTIQUE" : "ONLINE";
        String code = "APP-" + Integer.toString(100000 + RANDOM.nextInt(900000));
        jdbcClient.sql("""
                INSERT INTO styling_appointments (appointment_code, user_id, mode, location_code, scheduled_at,
                    occasion_note, share_closet_consent, personal_color_season, status)
                VALUES (:code, :uid, :mode, :loc, :at, :note, :consent, :season, 'REQUESTED')
                """)
                .param("code", code).param("uid", user.id()).param("mode", mode)
                .param("loc", req.locationCode()).param("at", req.scheduledAt())
                .param("note", req.occasionNote())
                .param("consent", Boolean.TRUE.equals(req.shareClosetConsent()))
                .param("season", req.personalColorSeason()).update();
        return Map.of("appointmentCode", code, "status", "REQUESTED", "mode", mode);
    }

    @GetMapping("/api/v1/styling-appointments/me")
    public List<Map<String, Object>> mine(@AuthenticationPrincipal Jwt jwt) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        return jdbcClient.sql("""
                SELECT appointment_code, mode, location_code, scheduled_at, duration_minutes,
                       occasion_note, share_closet_consent, personal_color_season, status, stylist_notes
                FROM styling_appointments WHERE user_id = :uid ORDER BY scheduled_at DESC
                """).param("uid", user.id()).query((rs, row) -> Map.<String, Object>of(
                "appointmentCode", rs.getString("appointment_code"),
                "mode", rs.getString("mode"),
                "locationCode", rs.getString("location_code") == null ? "" : rs.getString("location_code"),
                "scheduledAt", rs.getTimestamp("scheduled_at").toInstant().toString(),
                "durationMinutes", rs.getInt("duration_minutes"),
                "status", rs.getString("status"),
                "shareClosetConsent", rs.getBoolean("share_closet_consent")
        )).list();
    }

    @GetMapping("/api/v1/admin/appointments")
    @PreAuthorize("hasAnyRole('ADMIN', 'CSKH')")
    public List<Map<String, Object>> adminList(@RequestParam(required = false) String status) {
        return jdbcClient.sql("""
                SELECT a.appointment_code, a.user_id, u.full_name, u.email, a.mode, a.location_code,
                       a.scheduled_at, a.share_closet_consent, a.personal_color_season, a.status, a.occasion_note
                FROM styling_appointments a
                JOIN users u ON u.id = a.user_id
                WHERE (:status IS NULL OR a.status = :status)
                ORDER BY a.scheduled_at DESC
                """).param("status", status == null || status.isBlank() ? null : status.trim())
                .query((rs, row) -> Map.<String, Object>of(
                        "appointmentCode", rs.getString("appointment_code"),
                        "userId", rs.getLong("user_id"),
                        "customerName", rs.getString("full_name"),
                        "customerEmail", rs.getString("email"),
                        "mode", rs.getString("mode"),
                        "scheduledAt", rs.getTimestamp("scheduled_at").toInstant().toString(),
                        "shareClosetConsent", rs.getBoolean("share_closet_consent"),
                        "status", rs.getString("status")
                )).list();
    }

    @PatchMapping("/api/v1/admin/appointments/{code}")
    @PreAuthorize("hasAnyRole('ADMIN', 'CSKH')")
    @Transactional
    public Map<String, Object> adminUpdate(@PathVariable String code, @RequestBody Map<String, String> body) {
        String status = body.get("status");
        if (status != null) {
            int updated = jdbcClient.sql("UPDATE styling_appointments SET status = :st, stylist_notes = COALESCE(:notes, stylist_notes) WHERE appointment_code = :code")
                    .param("st", status.trim().toUpperCase()).param("notes", body.get("stylistNotes")).param("code", code).update();
            if (updated == 0) {
                throw new NotFoundException("APPOINTMENT_NOT_FOUND", "Không tìm thấy lịch tư vấn.");
            }
        }
        return Map.of("appointmentCode", code, "updated", true);
    }

    @GetMapping("/api/v1/admin/appointments/{code}/client-profile")
    @PreAuthorize("hasAnyRole('ADMIN', 'CSKH')")
    public Map<String, Object> clientProfile(@PathVariable String code) {
        var row = jdbcClient.sql("SELECT user_id, share_closet_consent, personal_color_season FROM styling_appointments WHERE appointment_code = :code")
                .param("code", code).query((rs, r) -> Map.<String, Object>of(
                        "userId", rs.getLong("user_id"),
                        "consent", rs.getBoolean("share_closet_consent"),
                        "season", rs.getString("personal_color_season") == null ? "" : rs.getString("personal_color_season")
                )).optional()
                .orElseThrow(() -> new NotFoundException("APPOINTMENT_NOT_FOUND", "Không tìm thấy lịch tư vấn."));

        boolean consent = Boolean.TRUE.equals(row.get("consent"));
        List<Map<String, Object>> closet = consent
                ? jdbcClient.sql("SELECT id, name, category, color_name FROM closet_items WHERE user_id = :uid LIMIT 30")
                    .param("uid", row.get("userId"))
                    .query((rs, r) -> Map.<String, Object>of(
                            "id", rs.getLong("id"), "name", rs.getString("name"),
                            "category", rs.getString("category"),
                            "colorName", rs.getString("color_name") == null ? "" : rs.getString("color_name")
                    )).list()
                : List.of();
        return Map.of("closetShared", consent, "personalColorSeason", row.get("season"), "closetItems", closet);
    }

    public record BookRequest(String mode, String locationCode, Instant scheduledAt, String occasionNote,
                              Boolean shareClosetConsent, String personalColorSeason) {}
}
