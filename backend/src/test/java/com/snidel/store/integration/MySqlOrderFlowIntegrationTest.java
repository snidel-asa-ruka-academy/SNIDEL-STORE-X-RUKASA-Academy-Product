package com.snidel.store.integration;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.order.dto.request.PlaceOrderRequest;
import com.snidel.store.order.dto.response.PlaceOrderResponse;
import com.snidel.store.order.service.OrderPlacementService;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.payment.service.PaymentService;
import com.snidel.store.payment.strategy.HmacSigner;
import com.snidel.store.shared.exception.ConflictException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "spring.flyway.locations=classpath:db/migration",
        "app.sepay.secret-key=it-secret",
        "app.scheduler.sepay-expiry-ms=3600000",
        "app.scheduler.cod-expiry-ms=3600000"
})
class MySqlOrderFlowIntegrationTest {

    private static final String SEPAY_SECRET = "it-secret";

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.9")
            .withDatabaseName("snidel_store")
            .withUsername("snidel")
            .withPassword("snidel_test");

    @DynamicPropertySource
    static void registerDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    @Autowired private JdbcClient jdbcClient;
    @Autowired private CatalogApi catalogApi;
    @Autowired private OrderPlacementService orderPlacementService;
    @Autowired private PaymentService paymentService;

    @Test
    void flywayMigrationAndHibernateValidation_createAll23Tables() {
        Long tables = jdbcClient.sql(
                        "SELECT COUNT(*) FROM information_schema.tables "
                                + "WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'")
                .query(Long.class)
                .single();
        assertThat(tables).isEqualTo(23L);
    }

    @Test
    void decreaseStock_isAtomicAndNeverGoesNegative() throws Exception {
        String suffix = suffix();
        long variantId = insertCatalog(suffix, 5);

        catalogApi.decreaseStockOrThrow(variantId, 3);
        assertThat(stockOf(variantId)).isEqualTo(2);

        assertThatThrownBy(() -> catalogApi.decreaseStockOrThrow(variantId, 3))
                .isInstanceOf(ConflictException.class);
        assertThat(stockOf(variantId)).isEqualTo(2);

        // 10 threads race for 2 remaining units -> exactly 2 succeed
        List<Boolean> outcomes = runConcurrently(10, () -> {
            try {
                catalogApi.decreaseStockOrThrow(variantId, 1);
                return true;
            } catch (ConflictException ex) {
                return false;
            }
        });
        assertThat(outcomes.stream().filter(Boolean::booleanValue).count()).isEqualTo(2);
        assertThat(stockOf(variantId)).isZero();
    }

    @Test
    void placeOrder_sameIdempotencyKeyConcurrently_createsSingleOrderAndReplays() throws Exception {
        String suffix = suffix();
        long userId = insertUser(suffix);
        String firebaseUid = "uid-" + suffix;
        long variantId = insertCatalog(suffix, 10);
        long cartId = insertCart(userId);
        insertCartItem(cartId, variantId, 2);

        PlaceOrderRequest request = new PlaceOrderRequest(
                null, "Anh", "0909123456", "72 Le Thanh Ton, Q1", PaymentMethod.COD, null);
        String idemKey = "idem-" + suffix;

        List<PlaceOrderResponse> responses = runConcurrently(2,
                () -> orderPlacementService.placeOrder(firebaseUid, request, idemKey));

        assertThat(responses).hasSize(2);
        String code = responses.get(0).order().orderCode();
        assertThat(responses.get(1).order().orderCode()).isEqualTo(code);

        Long orderCount = jdbcClient.sql(
                        "SELECT COUNT(*) FROM orders WHERE user_id = :userId AND idempotency_key = :idemKey")
                .param("userId", userId).param("idemKey", idemKey)
                .query(Long.class).single();
        assertThat(orderCount).isEqualTo(1L);

        Long itemCount = jdbcClient.sql(
                        "SELECT COUNT(*) FROM order_items oi JOIN orders o ON o.id = oi.order_id WHERE o.order_code = :code")
                .param("code", code).query(Long.class).single();
        assertThat(itemCount).isEqualTo(1L);

        assertThat(stockOf(variantId)).isEqualTo(8);
        Long remainingCartItems = jdbcClient.sql("SELECT COUNT(*) FROM cart_items WHERE cart_id = :cartId")
                .param("cartId", cartId).query(Long.class).single();
        assertThat(remainingCartItems).isZero();
    }

    @Test
    void sePayWebhook_duplicateConcurrentDelivery_isIdempotentAndMarksOrderPaid() throws Exception {
        String suffix = suffix();
        long userId = insertUser(suffix);
        String firebaseUid = "uid-" + suffix;
        String orderCode = "SO-IT-" + suffix;
        long orderId = insertSePayPendingOrder(userId, orderCode);
        insertPendingPayment(orderId, orderCode, orderCode + "-1", 130000);

        String providerTxId = "PROVIDER-" + suffix;
        String rawBody = """
                {"id":"%s","order_invoice_number":"%s","merchant_request_id":"%s-1","status":"SUCCESS","amount":"130000"}
                """.formatted(providerTxId, orderCode, orderCode);
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String signature = "sha256=" + HmacSigner.hmacSha256Hex(timestamp + "." + rawBody, SEPAY_SECRET);

        List<Map<String, Boolean>> results = runConcurrently(2,
                () -> paymentService.handleSePayWebhook(rawBody, signature, timestamp));

        assertThat(results).hasSize(2);
        assertThat(results).allSatisfy(r -> assertThat(r).containsEntry("success", true));

        Long txCount = jdbcClient.sql(
                        "SELECT COUNT(*) FROM payment_transactions WHERE provider = 'SEPAY' AND provider_transaction_id = :txId")
                .param("txId", providerTxId).query(Long.class).single();
        assertThat(txCount).isEqualTo(1L);

        String txStatus = jdbcClient.sql(
                        "SELECT status FROM payment_transactions WHERE provider_transaction_id = :txId")
                .param("txId", providerTxId).query(String.class).single();
        assertThat(txStatus).isEqualTo("SUCCEEDED");

        String paymentStatus = jdbcClient.sql("SELECT payment_status FROM orders WHERE id = :id")
                .param("id", orderId).query(String.class).single();
        assertThat(paymentStatus).isEqualTo("PAID");

        var statusResponse = paymentService.getPaymentStatus(firebaseUid, orderCode);
        assertThat(statusResponse.paymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(statusResponse.amount()).isEqualByComparingTo("130000");
    }

    // ==================== Helpers ====================

    private long insertUser(String suffix) {
        String uid = "uid-" + suffix;
        jdbcClient.sql("""
                        INSERT INTO users (firebase_uid, email, full_name, role, status)
                        VALUES (:uid, :email, :fullName, 'CUSTOMER', 'ACTIVE')
                        """)
                .param("uid", uid)
                .param("email", "u-" + suffix + "@snidel.vn")
                .param("fullName", "Test User")
                .update();
        return jdbcClient.sql("SELECT id FROM users WHERE firebase_uid = :uid")
                .param("uid", uid).query(Long.class).single();
    }

    private long insertCatalog(String suffix, int stock) {
        jdbcClient.sql("INSERT INTO categories (name, slug, status) VALUES (:name, :slug, 'ACTIVE')")
                .param("name", "Category " + suffix)
                .param("slug", "cat-" + suffix)
                .update();
        long categoryId = jdbcClient.sql("SELECT id FROM categories WHERE slug = :slug")
                .param("slug", "cat-" + suffix).query(Long.class).single();

        jdbcClient.sql("""
                        INSERT INTO products (category_id, name, slug, base_price, status)
                        VALUES (:categoryId, :name, :slug, 1000000, 'ACTIVE')
                        """)
                .param("categoryId", categoryId)
                .param("name", "Product " + suffix)
                .param("slug", "prod-" + suffix)
                .update();
        long productId = jdbcClient.sql("SELECT id FROM products WHERE slug = :slug")
                .param("slug", "prod-" + suffix).query(Long.class).single();

        jdbcClient.sql("""
                        INSERT INTO product_variants (product_id, sku, color_name, size, price, stock, status)
                        VALUES (:productId, :sku, 'Ivory', 'FREE', 1000000, :stock, 'ACTIVE')
                        """)
                .param("productId", productId)
                .param("sku", "SKU-" + suffix)
                .param("stock", stock)
                .update();
        return jdbcClient.sql("SELECT id FROM product_variants WHERE sku = :sku")
                .param("sku", "SKU-" + suffix).query(Long.class).single();
    }

    private int stockOf(long variantId) {
        return jdbcClient.sql("SELECT stock FROM product_variants WHERE id = :id")
                .param("id", variantId).query(Integer.class).single();
    }

    private long insertCart(long userId) {
        jdbcClient.sql("INSERT INTO carts (user_id) VALUES (:userId)")
                .param("userId", userId).update();
        return jdbcClient.sql("SELECT id FROM carts WHERE user_id = :userId")
                .param("userId", userId).query(Long.class).single();
    }

    private void insertCartItem(long cartId, long variantId, int quantity) {
        jdbcClient.sql("INSERT INTO cart_items (cart_id, variant_id, quantity) VALUES (:cartId, :variantId, :qty)")
                .param("cartId", cartId)
                .param("variantId", variantId)
                .param("qty", quantity)
                .update();
    }

    private long insertSePayPendingOrder(long userId, String orderCode) {
        jdbcClient.sql("""
                        INSERT INTO orders (
                            order_code, user_id, status, payment_method, payment_status, payment_expires_at,
                            subtotal, shipping_fee, discount_amount, total_amount,
                            recipient_name, recipient_phone, shipping_address_snapshot
                        ) VALUES (
                            :code, :userId, 'PENDING', 'SEPAY', 'UNPAID', :expiresAt,
                            100000, 30000, 0, 130000,
                            'Anh', '0909123456', '72 Le Thanh Ton, Q1'
                        )
                        """)
                .param("code", orderCode)
                .param("userId", userId)
                .param("expiresAt", java.sql.Timestamp.from(Instant.now().plusSeconds(1800)))
                .update();
        return jdbcClient.sql("SELECT id FROM orders WHERE order_code = :code")
                .param("code", orderCode).query(Long.class).single();
    }

    private void insertPendingPayment(long orderId, String orderCode, String merchantRequestId, int amount) {
        jdbcClient.sql("""
                        INSERT INTO payment_transactions (
                            order_id, order_code, provider, type, merchant_request_id, amount, currency, status
                        ) VALUES (
                            :orderId, :orderCode, 'SEPAY', 'PAYMENT', :merchantRequestId, :amount, 'VND', 'PENDING'
                        )
                        """)
                .param("orderId", orderId)
                .param("orderCode", orderCode)
                .param("merchantRequestId", merchantRequestId)
                .param("amount", amount)
                .update();
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    private static <T> List<T> runConcurrently(int threads, ThrowingSupplier<T> supplier) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CyclicBarrier barrier = new CyclicBarrier(threads);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    return supplier.get();
                }));
            }
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
