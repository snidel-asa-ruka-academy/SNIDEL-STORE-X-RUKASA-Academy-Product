package com.snidel.store.realtime;

import com.snidel.store.shared.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class RealtimeTicketService {

    public static final String SCOPE_ORDER = "ORDER";
    public static final String SCOPE_ADMIN = "ADMIN";

    private static final int TICKET_BYTES = 32;
    private static final long TTL_SECONDS = 60L;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Clock clock;
    private final ConcurrentHashMap<String, TicketRecord> tickets = new ConcurrentHashMap<>();

    public RealtimeTicketResponse issueOrderTicket(String orderCode) {
        return issue(SCOPE_ORDER, orderCode);
    }

    public RealtimeTicketResponse issueAdminTicket() {
        return issue(SCOPE_ADMIN, null);
    }

    private RealtimeTicketResponse issue(String scope, String target) {
        String ticket = generateTicket();
        Instant expiresAt = Instant.now(clock).plusSeconds(TTL_SECONDS);
        tickets.put(ticket, new TicketRecord(scope, target, expiresAt));
        return new RealtimeTicketResponse(ticket, expiresAt);
    }

    public void consume(String ticket, String scope, String target) {
        if (ticket == null || ticket.isBlank()) {
            throw new UnauthorizedException("INVALID_REALTIME_TICKET", "Thiếu mã truy cập realtime.");
        }
        TicketRecord record = tickets.remove(ticket);
        if (record == null) {
            throw new UnauthorizedException("INVALID_REALTIME_TICKET", "Mã truy cập realtime không hợp lệ hoặc đã được sử dụng.");
        }
        Instant now = Instant.now(clock);
        if (!record.expiresAt().isAfter(now)) {
            throw new UnauthorizedException("INVALID_REALTIME_TICKET", "Mã truy cập realtime đã hết hạn.");
        }
        if (!record.scope().equals(scope)) {
            throw new UnauthorizedException("INVALID_REALTIME_TICKET", "Mã truy cập realtime không đúng phạm vi.");
        }
        if (target != null && !target.equals(record.target())) {
            throw new UnauthorizedException("INVALID_REALTIME_TICKET", "Mã truy cập realtime không đúng đơn hàng.");
        }
    }

    @Scheduled(fixedRate = 60000)
    public void cleanupExpired() {
        Instant now = Instant.now(clock);
        tickets.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
    }

    int activeTicketCount() {
        return tickets.size();
    }

    private static String generateTicket() {
        byte[] bytes = new byte[TICKET_BYTES];
        RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(TICKET_BYTES * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private record TicketRecord(String scope, String target, Instant expiresAt) {
    }
}
