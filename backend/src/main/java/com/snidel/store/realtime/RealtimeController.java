package com.snidel.store.realtime;

import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.dto.request.GuestOrderLookupRequest;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import com.snidel.store.shared.exception.NotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class RealtimeController {

    private final RealtimeTicketService ticketService;
    private final RealtimeEventHub eventHub;
    private final IdentityApi identityApi;
    private final OrderRepository orderRepository;
    private final GuestOrderRateLimiter guestOrderRateLimiter;

    @PostMapping("/realtime/orders/{code}/ticket")
    public RealtimeTicketResponse issueOrderTicket(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String code
    ) {
        AuthenticatedUser user = identityApi.requireActiveUser(jwt.getSubject());
        Order order = orderRepository.findByOrderCode(code)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));
        if (order.getUserId() == null || !order.getUserId().equals(user.id())) {
            throw new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng.");
        }
        return ticketService.issueOrderTicket(order.getOrderCode());
    }

    @PostMapping("/orders/guest/realtime-ticket")
    public RealtimeTicketResponse issueGuestOrderTicket(
            @Valid @RequestBody GuestOrderLookupRequest request,
            HttpServletRequest httpRequest
    ) {
        guestOrderRateLimiter.assertAllowed(clientIp(httpRequest));
        Order order = requireGuestOrder(request.orderCode().trim(), request.contact().trim());
        return ticketService.issueOrderTicket(order.getOrderCode());
    }

    @GetMapping(value = "/realtime/orders/{code}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamOrder(
            @PathVariable String code,
            @RequestParam(value = "ticket", required = false) String ticket,
            HttpServletResponse response
    ) {
        ticketService.consume(ticket, RealtimeTicketService.SCOPE_ORDER, code);
        applyStreamHeaders(response);
        return eventHub.subscribeOrder(code);
    }

    @PostMapping("/admin/realtime/ticket")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF', 'CSKH', 'MERCHANDISER')")
    public RealtimeTicketResponse issueAdminTicket() {
        return ticketService.issueAdminTicket();
    }

    @GetMapping(value = "/admin/realtime/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamAdmin(
            @RequestParam(value = "ticket", required = false) String ticket,
            HttpServletResponse response
    ) {
        ticketService.consume(ticket, RealtimeTicketService.SCOPE_ADMIN, null);
        applyStreamHeaders(response);
        return eventHub.subscribeAdmin();
    }

    private Order requireGuestOrder(String orderCode, String contact) {
        Order order = orderRepository.findByOrderCode(orderCode)
                .orElseThrow(() -> new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng khớp với thông tin tra cứu."));
        boolean matchesEmail = order.getGuestEmail() != null && order.getGuestEmail().equalsIgnoreCase(contact);
        boolean matchesPhone = order.getGuestPhone() != null && order.getGuestPhone().equals(contact);
        if (!matchesEmail && !matchesPhone) {
            throw new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng khớp với thông tin tra cứu.");
        }
        return order;
    }

    private static void applyStreamHeaders(HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache, no-transform");
    }

    private static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
