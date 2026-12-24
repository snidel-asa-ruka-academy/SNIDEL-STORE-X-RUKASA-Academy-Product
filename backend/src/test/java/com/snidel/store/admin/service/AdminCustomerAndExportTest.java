package com.snidel.store.admin.service;

import com.snidel.store.admin.dto.response.AdminCustomerResponse;
import com.snidel.store.identity.domain.UserRole;
import com.snidel.store.identity.domain.UserStatus;
import com.snidel.store.identity.entity.User;
import com.snidel.store.identity.repository.UserRepository;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminCustomerAndExportTest {

    private static final Instant T1 = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-02T08:00:00Z");
    private static final Instant T3 = Instant.parse("2026-12-03T08:00:00Z");

    @Mock
    private UserRepository userRepository;
    @Mock
    private OrderRepository orderRepository;

    private AdminCustomerService customerService;
    private OrderCsvExportService exportService;

    @BeforeEach
    void setUp() {
        customerService = new AdminCustomerService(userRepository, orderRepository);
        exportService = new OrderCsvExportService(orderRepository);
    }

    private static User customer(long id, String email, String fullName, String phone) {
        User user = User.builder()
                .firebaseUid("uid-" + id)
                .email(email)
                .fullName(fullName)
                .phone(phone)
                .passwordHash("$2a$10$secret-hash")
                .role(UserRole.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .build();
        user.setId(id);
        user.setCreatedAt(T1);
        return user;
    }

    private static Order order(
            long id,
            long userId,
            String code,
            OrderStatus status,
            PaymentStatus paymentStatus,
            String amount,
            Instant createdAt
    ) {
        Order order = Order.builder()
                .orderCode(code)
                .userId(userId)
                .status(status)
                .paymentMethod(PaymentMethod.COD)
                .paymentStatus(paymentStatus)
                .subtotal(new BigDecimal(amount))
                .totalAmount(new BigDecimal(amount))
                .recipientName("Nguyen An")
                .recipientPhone("0909123456")
                .shippingAddressSnapshot("72 Le Thanh Ton, Quan 1")
                .note("Giao gio hanh chinh")
                .build();
        order.setId(id);
        order.setCreatedAt(createdAt);
        return order;
    }

    @Test
    void listCustomers_aggregatesOrdersAndAppliesSearch() {
        User an = customer(7L, "an@example.com", "Nguyen An", "0909123456");
        User binh = customer(8L, "binh@example.com", "Tran Binh", "0909000111");
        when(userRepository.findCustomers(UserRole.CUSTOMER, "%an%"))
                .thenReturn(List.of(an, binh));
        when(orderRepository.findByUserIdIn(List.of(7L, 8L))).thenReturn(List.of(
                order(101L, 7L, "SO-1", OrderStatus.COMPLETED, PaymentStatus.UNPAID, "1000000", T2),
                order(102L, 7L, "SO-2", OrderStatus.CONFIRMED, PaymentStatus.PAID, "500000", T3),
                order(103L, 7L, "SO-3", OrderStatus.CANCELLED, PaymentStatus.PAID, "900000", T3),
                order(104L, 7L, "SO-4", OrderStatus.PENDING, PaymentStatus.UNPAID, "300000", T2),
                order(105L, 7L, "SO-5", OrderStatus.SHIPPING, PaymentStatus.PAID, "250000", T1)
        ));

        List<AdminCustomerResponse> result = customerService.listCustomers("  AN  ");

        assertThat(result).hasSize(2);
        AdminCustomerResponse anResponse = result.get(0);
        assertThat(anResponse.id()).isEqualTo(7L);
        assertThat(anResponse.fullName()).isEqualTo("Nguyen An");
        assertThat(anResponse.email()).isEqualTo("an@example.com");
        assertThat(anResponse.phone()).isEqualTo("0909123456");
        assertThat(anResponse.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(anResponse.totalOrders()).isEqualTo(3);
        assertThat(anResponse.totalSpent()).isEqualByComparingTo("1750000");
        assertThat(anResponse.lastOrderAt()).isEqualTo(T3);
        assertThat(anResponse.createdAt()).isEqualTo(T1);

        AdminCustomerResponse binhResponse = result.get(1);
        assertThat(binhResponse.totalOrders()).isZero();
        assertThat(binhResponse.totalSpent()).isEqualByComparingTo("0");
        assertThat(binhResponse.lastOrderAt()).isNull();

        verify(userRepository).findCustomers(UserRole.CUSTOMER, "%an%");
    }

    @Test
    void listCustomers_whenSearchBlank_passesNullPattern() {
        when(userRepository.findCustomers(UserRole.CUSTOMER, null)).thenReturn(List.of());

        assertThat(customerService.listCustomers("   ")).isEmpty();
        verify(userRepository).findCustomers(UserRole.CUSTOMER, null);
    }

    @Test
    void adminCustomerResponse_neverExposesPasswordOrTokenFields() {
        List<String> names = Arrays.stream(AdminCustomerResponse.class.getRecordComponents())
                .map(component -> component.getName().toLowerCase(Locale.ROOT))
                .toList();

        assertThat(names)
                .containsExactly(
                        "id", "fullname", "email", "phone", "status",
                        "totalorders", "totalspent", "lastorderat", "createdat"
                )
                .noneMatch(name -> name.contains("password") || name.contains("token") || name.contains("secret"));
    }

    @Test
    void exportOrdersCsv_hasUtf8BomAndFilters() {
        Order order = order(
                201L, 7L, "SO-2026-100001",
                OrderStatus.COMPLETED, PaymentStatus.PAID, "1750000", T2
        );
        when(orderRepository.findOrdersForExport(OrderStatus.COMPLETED, PaymentStatus.PAID))
                .thenReturn(List.of(order));

        byte[] bytes = exportService.exportOrdersCsv(OrderStatus.COMPLETED, PaymentStatus.PAID);

        assertThat(bytes).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
        String csv = new String(bytes, StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFF");
        assertThat(csv).contains("orderCode,status,paymentMethod,paymentStatus,totalAmount");
        assertThat(csv).contains("SO-2026-100001,COMPLETED,COD,PAID,1750000");
        verify(orderRepository).findOrdersForExport(OrderStatus.COMPLETED, PaymentStatus.PAID);
    }

    @Test
    void exportOrdersCsv_neutralizesFormulaInjectionCells() {
        Order order = Order.builder()
                .orderCode("SO-2026-100002")
                .userId(7L)
                .status(OrderStatus.COMPLETED)
                .paymentMethod(PaymentMethod.COD)
                .paymentStatus(PaymentStatus.PAID)
                .subtotal(new BigDecimal("1000000"))
                .totalAmount(new BigDecimal("1000000"))
                .recipientName("=SUM(A1:A2)")
                .recipientPhone("+84909123456")
                .shippingAddressSnapshot("-cmd|' /C calc'!A0")
                .guestEmail("@evil.example.com")
                .guestPhone("\t0909")
                .note("\r=HYPERLINK(\"http://evil\")")
                .voucherCode("+VOUCHER")
                .build();
        order.setId(202L);
        order.setCreatedAt(T2);
        when(orderRepository.findOrdersForExport(null, null)).thenReturn(List.of(order));

        String csv = new String(exportService.exportOrdersCsv(null, null), StandardCharsets.UTF_8);
        String row = csv.split("\r\n")[1];

        assertThat(row).contains("'=SUM(A1:A2)");
        assertThat(row).contains("'+84909123456");
        assertThat(row).contains("'-cmd|' /C calc'!A0");
        assertThat(row).contains("'@evil.example.com");
        assertThat(row).contains("'\t0909");
        assertThat(row).contains("\"'\r=HYPERLINK(\"\"http://evil\"\")\"");
        assertThat(row).contains("'+VOUCHER");
    }

    @Test
    void escapeCsvCell_handlesTriggersQuotingAndNull() {
        assertThat(OrderCsvExportService.escapeCsvCell(null)).isEmpty();
        assertThat(OrderCsvExportService.escapeCsvCell("")).isEmpty();
        assertThat(OrderCsvExportService.escapeCsvCell("normal")).isEqualTo("normal");
        assertThat(OrderCsvExportService.escapeCsvCell("=1+1")).isEqualTo("'=1+1");
        assertThat(OrderCsvExportService.escapeCsvCell("+1")).isEqualTo("'+1");
        assertThat(OrderCsvExportService.escapeCsvCell("-1")).isEqualTo("'-1");
        assertThat(OrderCsvExportService.escapeCsvCell("@x")).isEqualTo("'@x");
        assertThat(OrderCsvExportService.escapeCsvCell("\tx")).isEqualTo("'\tx");
        assertThat(OrderCsvExportService.escapeCsvCell("\rx")).isEqualTo("\"'\rx\"");
        assertThat(OrderCsvExportService.escapeCsvCell("a,\"b\"")).isEqualTo("\"a,\"\"b\"\"\"");
    }
}
