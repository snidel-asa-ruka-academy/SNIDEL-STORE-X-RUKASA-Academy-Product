package com.snidel.store.realtime;

import com.snidel.store.shared.exception.UnauthorizedException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RealtimeTicketServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advanceSeconds(long seconds) {
            now = now.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void issueOrderTicket_returns64HexCharsWith60sTtl() {
        RealtimeTicketService service = new RealtimeTicketService(Clock.fixed(NOW, ZoneOffset.UTC));

        RealtimeTicketResponse response = service.issueOrderTicket("SO-1");

        assertThat(response.ticket()).matches("[0-9a-f]{64}");
        assertThat(response.expiresAt()).isEqualTo(NOW.plusSeconds(60));
        assertThat(service.activeTicketCount()).isEqualTo(1);
    }

    @Test
    void consume_orderTicket_isSingleUse() {
        RealtimeTicketService service = new RealtimeTicketService(Clock.fixed(NOW, ZoneOffset.UTC));
        String ticket = service.issueOrderTicket("SO-1").ticket();

        assertThatCode(() -> service.consume(ticket, RealtimeTicketService.SCOPE_ORDER, "SO-1"))
                .doesNotThrowAnyException();
        assertThat(service.activeTicketCount()).isZero();

        assertThatThrownBy(() -> service.consume(ticket, RealtimeTicketService.SCOPE_ORDER, "SO-1"))
                .isInstanceOf(UnauthorizedException.class)
                .extracting("code").isEqualTo("INVALID_REALTIME_TICKET");
    }

    @Test
    void consume_missingOrBlankTicket_throws401() {
        RealtimeTicketService service = new RealtimeTicketService(Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.consume(null, RealtimeTicketService.SCOPE_ORDER, "SO-1"))
                .isInstanceOf(UnauthorizedException.class)
                .extracting("code").isEqualTo("INVALID_REALTIME_TICKET");
        assertThatThrownBy(() -> service.consume("  ", RealtimeTicketService.SCOPE_ORDER, "SO-1"))
                .isInstanceOf(UnauthorizedException.class)
                .extracting("code").isEqualTo("INVALID_REALTIME_TICKET");
    }

    @Test
    void consume_wrongOrderOrWrongScope_throws401AndConsumesTicket() {
        RealtimeTicketService service = new RealtimeTicketService(Clock.fixed(NOW, ZoneOffset.UTC));
        String orderTicket = service.issueOrderTicket("SO-1").ticket();

        assertThatThrownBy(() -> service.consume(orderTicket, RealtimeTicketService.SCOPE_ORDER, "SO-2"))
                .isInstanceOf(UnauthorizedException.class)
                .extracting("code").isEqualTo("INVALID_REALTIME_TICKET");
        assertThat(service.activeTicketCount()).isZero();

        String adminTicket = service.issueAdminTicket().ticket();
        assertThatThrownBy(() -> service.consume(adminTicket, RealtimeTicketService.SCOPE_ORDER, "SO-1"))
                .isInstanceOf(UnauthorizedException.class)
                .extracting("code").isEqualTo("INVALID_REALTIME_TICKET");
    }

    @Test
    void consume_expiredTicket_throws401() {
        MutableClock clock = new MutableClock(NOW);
        RealtimeTicketService service = new RealtimeTicketService(clock);
        String ticket = service.issueOrderTicket("SO-1").ticket();

        clock.advanceSeconds(61);

        assertThatThrownBy(() -> service.consume(ticket, RealtimeTicketService.SCOPE_ORDER, "SO-1"))
                .isInstanceOf(UnauthorizedException.class)
                .extracting("code").isEqualTo("INVALID_REALTIME_TICKET");
    }

    @Test
    void issueAdminTicket_consumesWithAdminScopeAndNullTarget() {
        RealtimeTicketService service = new RealtimeTicketService(Clock.fixed(NOW, ZoneOffset.UTC));
        String ticket = service.issueAdminTicket().ticket();

        assertThatCode(() -> service.consume(ticket, RealtimeTicketService.SCOPE_ADMIN, null))
                .doesNotThrowAnyException();
    }

    @Test
    void cleanupExpired_removesOnlyExpiredTickets() {
        MutableClock clock = new MutableClock(NOW);
        RealtimeTicketService service = new RealtimeTicketService(clock);
        service.issueOrderTicket("SO-1");
        clock.advanceSeconds(30);
        service.issueOrderTicket("SO-2");
        assertThat(service.activeTicketCount()).isEqualTo(2);

        clock.advanceSeconds(31);
        service.cleanupExpired();

        assertThat(service.activeTicketCount()).isEqualTo(1);
        assertThatCode(() -> service.consume(
                service.issueOrderTicket("SO-3").ticket(), RealtimeTicketService.SCOPE_ORDER, "SO-3"))
                .doesNotThrowAnyException();
    }

    @Test
    void issueTicket_expiresAtUsesClockInstant() {
        MutableClock clock = new MutableClock(NOW.plus(5, ChronoUnit.SECONDS));
        RealtimeTicketService service = new RealtimeTicketService(clock);

        RealtimeTicketResponse response = service.issueOrderTicket("SO-1");

        assertThat(response.expiresAt()).isEqualTo(NOW.plus(65, ChronoUnit.SECONDS));
    }
}
