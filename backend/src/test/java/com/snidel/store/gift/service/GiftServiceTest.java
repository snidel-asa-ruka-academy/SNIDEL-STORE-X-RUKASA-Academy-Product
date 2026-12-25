package com.snidel.store.gift.service;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.domain.StockMovementReason;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.gift.dto.request.ClaimGiftRequest;
import com.snidel.store.gift.dto.request.CreateGiftRequest;
import com.snidel.store.gift.dto.response.AdminGiftSummaryResponse;
import com.snidel.store.gift.dto.response.GiftCardResponse;
import com.snidel.store.gift.dto.response.GiftCreatedResponse;
import com.snidel.store.gift.dto.response.GiftVariantResponse;
import com.snidel.store.gift.entity.GiftOrder;
import com.snidel.store.gift.repository.GiftOrderRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.inventory.service.InventoryReservationService;
import com.snidel.store.order.domain.ActorType;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.entity.OrderStatusHistory;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.order.repository.OrderStatusHistoryRepository;
import com.snidel.store.payment.api.PaymentApi;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.config.SePayProperties;
import com.snidel.store.shared.event.GiftClaimedEvent;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GiftServiceTest {

    private static final String FIREBASE_UID = "fire-uid-1";
    private static final long USER_ID = 7L;
    private static final long PRODUCT_ID = 1L;
    private static final long SHADOW_ORDER_ID = 500L;
    private static final String SHADOW_ORDER_CODE = "SO-2026-ABCDEFGH";
    private static final String TOKEN = "gift_0123456789abcdef";
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant CLAIMED_AT = Instant.parse("2026-12-02T09:30:00Z");

    @Mock
    private GiftOrderRepository giftOrderRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductVariantRepository productVariantRepository;
    @Mock
    private ProductImageRepository productImageRepository;
    @Mock
    private IdentityApi identityApi;
    @Mock
    private PaymentApi paymentApi;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private InventoryReservationService inventoryReservationService;
    @Mock
    private CatalogApi catalogApi;

    private final SePayProperties sePayProperties = new SePayProperties(
            "merchant", "secret", "https://pay-sandbox.sepay.vn/v1/checkout/init", 300, 15, null);

    private GiftService service;

    @BeforeEach
    void setUp() {
        service = serviceAt(CREATED_AT);
    }

    private GiftService serviceAt(Instant now) {
        return new GiftService(
                giftOrderRepository,
                productRepository,
                productVariantRepository,
                productImageRepository,
                identityApi,
                Clock.fixed(now, ZoneOffset.UTC),
                paymentApi,
                orderRepository,
                orderItemRepository,
                orderStatusHistoryRepository,
                eventPublisher,
                sePayProperties,
                inventoryReservationService,
                catalogApi
        );
    }

    private static AuthenticatedUser user() {
        return new AuthenticatedUser(USER_ID, FIREBASE_UID, "an@example.com", "Nguyen An", "CUSTOMER", false);
    }

    private static Product product() {
        Product product = Product.builder()
                .categoryId(1L)
                .name("Áo tweed")
                .slug("ao-tweed")
                .editionCode("1023")
                .basePrice(new BigDecimal("1500000"))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(PRODUCT_ID);
        return product;
    }

    private static ProductVariant variant(long id, long productId, int stock, CatalogStatus status) {
        return variant(id, productId, stock, status, new BigDecimal("1500000"));
    }

    private static ProductVariant variant(long id, long productId, int stock, CatalogStatus status, BigDecimal price) {
        ProductVariant variant = ProductVariant.builder()
                .productId(productId)
                .sku("SKU-" + id)
                .colorName("Kem")
                .colorHex("#F5F0E6")
                .size("M")
                .price(price)
                .compareAtPrice(new BigDecimal("1800000"))
                .stock(stock)
                .status(status)
                .build();
        variant.setId(id);
        return variant;
    }

    private static GiftOrder giftOrder(String status) {
        GiftOrder order = GiftOrder.builder()
                .giftToken(TOKEN)
                .senderUserId(USER_ID)
                .senderName("Nguyen An")
                .recipientName("Tran Binh")
                .giftMessage("Chúc mừng sinh nhật")
                .productId(PRODUCT_ID)
                .editionCode("1023")
                .status(status)
                .build();
        order.setId(100L);
        order.setCreatedAt(CREATED_AT);
        return order;
    }

    private static GiftOrder prepaidGiftOrder(String status) {
        GiftOrder order = GiftOrder.builder()
                .giftToken(TOKEN)
                .senderUserId(USER_ID)
                .senderName("Nguyen An")
                .recipientName("Tran Binh")
                .giftMessage("Chúc mừng sinh nhật")
                .productId(PRODUCT_ID)
                .editionCode("1023")
                .status(status)
                .paymentStatus(GiftService.PAYMENT_PAID)
                .amountSnapshot(new BigDecimal("1500000"))
                .orderId(SHADOW_ORDER_ID)
                .build();
        order.setId(100L);
        order.setCreatedAt(CREATED_AT);
        return order;
    }

    private static Order shadowOrder() {
        Order order = Order.builder()
                .orderCode(SHADOW_ORDER_CODE)
                .userId(USER_ID)
                .status(OrderStatus.PENDING)
                .paymentMethod(PaymentMethod.SEPAY)
                .paymentStatus(PaymentStatus.PAID)
                .subtotal(new BigDecimal("1500000"))
                .shippingFee(BigDecimal.ZERO)
                .discountAmount(BigDecimal.ZERO)
                .totalAmount(new BigDecimal("1500000"))
                .recipientName("Tran Binh")
                .recipientPhone("PENDING_CLAIM")
                .shippingAddressSnapshot("Chờ người nhận nhập địa chỉ")
                .orderType("GIFT")
                .build();
        order.setId(SHADOW_ORDER_ID);
        return order;
    }

    private void stubCardLookups() {
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
        when(productVariantRepository.findByProductIdAndStatusOrderByIdAsc(PRODUCT_ID, CatalogStatus.ACTIVE))
                .thenReturn(List.of(variant(11L, PRODUCT_ID, 5, CatalogStatus.ACTIVE)));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(PRODUCT_ID)))
                .thenReturn(List.of(ProductImage.builder()
                        .productId(PRODUCT_ID)
                        .imageUrl("https://cdn/1.jpg")
                        .isPrimary(true)
                        .build()));
    }

    private static void assertNoPriceField(Class<?> recordType) {
        for (RecordComponent component : recordType.getRecordComponents()) {
            assertThat(component.getName().toLowerCase(Locale.ROOT))
                    .as("component %s of %s must not expose a price", component.getName(), recordType.getSimpleName())
                    .doesNotContain("price");
        }
    }

    @Test
    void createGift_legacyNonPrepaid_persistsPendingClaimGiftWithOpaqueToken() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("ao-tweed", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(product()));
        when(giftOrderRepository.existsByGiftToken(anyString())).thenReturn(false);
        when(giftOrderRepository.save(any(GiftOrder.class))).thenAnswer(inv -> {
            GiftOrder saved = inv.getArgument(0);
            saved.setId(100L);
            saved.setCreatedAt(CREATED_AT);
            return saved;
        });

        CreateGiftRequest req = new CreateGiftRequest(
                "  Nguyen An ", "  Tran Binh ", "  Chúc mừng sinh nhật  ", "ao-tweed", null, null, null, false);

        GiftCreatedResponse response = service.createGift(FIREBASE_UID, req);

        assertThat(response.giftToken()).matches("gift_[0-9a-f]{16}");
        assertThat(response.status()).isEqualTo(GiftService.STATUS_PENDING_CLAIM);
        assertThat(response.productName()).isEqualTo("Áo tweed");
        assertThat(response.recipientName()).isEqualTo("Tran Binh");
        assertThat(response.createdAt()).isEqualTo(CREATED_AT);
        assertThat(response.orderCode()).isNull();
        assertThat(response.paymentSession()).isNull();

        ArgumentCaptor<GiftOrder> captor = ArgumentCaptor.forClass(GiftOrder.class);
        verify(giftOrderRepository).save(captor.capture());
        GiftOrder saved = captor.getValue();
        assertThat(saved.getSenderUserId()).isEqualTo(USER_ID);
        assertThat(saved.getSenderName()).isEqualTo("Nguyen An");
        assertThat(saved.getGiftMessage()).isEqualTo("Chúc mừng sinh nhật");
        assertThat(saved.getProductId()).isEqualTo(PRODUCT_ID);
        assertThat(saved.getEditionCode()).isEqualTo("1023");
        assertThat(saved.getStatus()).isEqualTo(GiftService.STATUS_PENDING_CLAIM);
        assertThat(saved.getClaimedAt()).isNull();
        assertThat(saved.getOrderId()).isNull();
        verifyNoInteractions(orderRepository, paymentApi, catalogApi);
    }

    @Test
    void createGift_defaultPrepaid_createsShadowOrderAndInitiatesPayment() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("ao-tweed", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(product()));
        when(productVariantRepository.findByProductIdAndStatusOrderByIdAsc(PRODUCT_ID, CatalogStatus.ACTIVE))
                .thenReturn(List.of(
                        variant(11L, PRODUCT_ID, 5, CatalogStatus.ACTIVE, new BigDecimal("1500000")),
                        variant(12L, PRODUCT_ID, 2, CatalogStatus.ACTIVE, new BigDecimal("1700000"))
                ));
        when(giftOrderRepository.existsByGiftToken(anyString())).thenReturn(false);
        when(orderRepository.existsByOrderCode(anyString())).thenReturn(false);
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order saved = inv.getArgument(0);
            saved.setId(SHADOW_ORDER_ID);
            return saved;
        });
        PaymentSessionResponse session = new PaymentSessionResponse(
                PaymentMethod.SEPAY, true, "https://checkout", Map.of());
        when(paymentApi.initiatePayment(eq(SHADOW_ORDER_ID), anyString(), eq(PaymentMethod.SEPAY), any()))
                .thenReturn(session);
        when(giftOrderRepository.save(any(GiftOrder.class))).thenAnswer(inv -> {
            GiftOrder saved = inv.getArgument(0);
            saved.setId(100L);
            saved.setCreatedAt(CREATED_AT);
            return saved;
        });

        CreateGiftRequest req = new CreateGiftRequest(
                "  Nguyen An ", "  Tran Binh ", "  Chúc mừng sinh nhật  ", "ao-tweed", null, null, null, null);

        GiftCreatedResponse response = service.createGift(FIREBASE_UID, req);

        assertThat(response.giftToken()).matches("gift_[0-9a-f]{16}");
        assertThat(response.status()).isEqualTo(GiftService.STATUS_PENDING_PAYMENT);
        assertThat(response.paymentStatus()).isEqualTo(GiftService.PAYMENT_UNPAID);
        assertThat(response.cardTheme()).isEqualTo("1023");
        assertThat(response.orderCode()).matches("SO-2026-[23456789ABCDEFGHJKMNPQRSTUVWXYZ]{8}");
        assertThat(response.amountSnapshot()).isEqualByComparingTo("1700000");
        assertThat(response.paymentSession()).isSameAs(session);

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(orderCaptor.capture());
        Order savedOrder = orderCaptor.getValue();
        assertThat(savedOrder.getOrderType()).isEqualTo("GIFT");
        assertThat(savedOrder.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(savedOrder.getPaymentMethod()).isEqualTo(PaymentMethod.SEPAY);
        assertThat(savedOrder.getPaymentStatus()).isEqualTo(PaymentStatus.UNPAID);
        assertThat(savedOrder.getTotalAmount()).isEqualByComparingTo("1700000");
        assertThat(savedOrder.getUserId()).isEqualTo(USER_ID);
        assertThat(savedOrder.getRecipientName()).isEqualTo("Tran Binh");
        assertThat(savedOrder.getPaymentExpiresAt()).isEqualTo(CREATED_AT.plus(15, ChronoUnit.MINUTES));

        verify(paymentApi).initiatePayment(
                eq(SHADOW_ORDER_ID), anyString(), eq(PaymentMethod.SEPAY), eq(new BigDecimal("1700000")));

        ArgumentCaptor<GiftOrder> giftCaptor = ArgumentCaptor.forClass(GiftOrder.class);
        verify(giftOrderRepository).save(giftCaptor.capture());
        GiftOrder savedGift = giftCaptor.getValue();
        assertThat(savedGift.getStatus()).isEqualTo(GiftService.STATUS_PENDING_PAYMENT);
        assertThat(savedGift.getPaymentStatus()).isEqualTo(GiftService.PAYMENT_UNPAID);
        assertThat(savedGift.getOrderId()).isEqualTo(SHADOW_ORDER_ID);
        assertThat(savedGift.getAmountSnapshot()).isEqualByComparingTo("1700000");
        assertThat(savedGift.getScheduledSendAt()).isNull();
        assertThat(savedGift.getExpiresAt()).isNull();
    }

    @Test
    void createGift_prepaidInvalidCardTheme_throws400() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("ao-tweed", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(product()));

        CreateGiftRequest req = new CreateGiftRequest(
                "Nguyen An", "Tran Binh", null, "ao-tweed", null, "9999", null, true);

        assertThatThrownBy(() -> service.createGift(FIREBASE_UID, req))
                .isInstanceOf(BadRequestException.class)
                .extracting("code").isEqualTo("INVALID_CARD_THEME");
        verifyNoInteractions(orderRepository, paymentApi);
    }

    @Test
    void createGift_prepaidScheduledSendAtOutOfWindow_throws400() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("ao-tweed", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(product()));

        CreateGiftRequest req = new CreateGiftRequest(
                "Nguyen An", "Tran Binh", null, "ao-tweed", null, null,
                CREATED_AT.plus(31, ChronoUnit.DAYS), true);

        assertThatThrownBy(() -> service.createGift(FIREBASE_UID, req))
                .isInstanceOf(BadRequestException.class)
                .extracting("code").isEqualTo("INVALID_SCHEDULED_SEND_AT");
        verifyNoInteractions(orderRepository, paymentApi);
    }

    @Test
    void createGift_missingOrInactiveProduct_throws404() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("missing", CatalogStatus.ACTIVE))
                .thenReturn(Optional.empty());
        CreateGiftRequest req = new CreateGiftRequest("Nguyen An", "Tran Binh", null, "missing", null);

        assertThatThrownBy(() -> service.createGift(FIREBASE_UID, req))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("PRODUCT_NOT_FOUND");
        verify(giftOrderRepository, never()).save(any());
    }

    @Test
    void getGiftCard_returnsInStockVariantsOnlyAndNoPriceFields() {
        when(giftOrderRepository.findByGiftToken(TOKEN))
                .thenReturn(Optional.of(giftOrder(GiftService.STATUS_PENDING_CLAIM)));
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
        when(productVariantRepository.findByProductIdAndStatusOrderByIdAsc(PRODUCT_ID, CatalogStatus.ACTIVE))
                .thenReturn(List.of(
                        variant(11L, PRODUCT_ID, 5, CatalogStatus.ACTIVE),
                        variant(12L, PRODUCT_ID, 0, CatalogStatus.ACTIVE)
                ));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(PRODUCT_ID)))
                .thenReturn(List.of(ProductImage.builder()
                        .productId(PRODUCT_ID)
                        .imageUrl("https://cdn/1.jpg")
                        .isPrimary(true)
                        .build()));

        GiftCardResponse response = service.getGiftCard(TOKEN);

        assertThat(response.giftToken()).isEqualTo(TOKEN);
        assertThat(response.senderName()).isEqualTo("Nguyen An");
        assertThat(response.recipientName()).isEqualTo("Tran Binh");
        assertThat(response.giftMessage()).isEqualTo("Chúc mừng sinh nhật");
        assertThat(response.productName()).isEqualTo("Áo tweed");
        assertThat(response.productSlug()).isEqualTo("ao-tweed");
        assertThat(response.primaryImageUrl()).isEqualTo("https://cdn/1.jpg");
        assertThat(response.editionCode()).isEqualTo("1023");
        assertThat(response.status()).isEqualTo(GiftService.STATUS_PENDING_CLAIM);
        assertThat(response.availableVariants()).hasSize(1);
        GiftVariantResponse variant = response.availableVariants().get(0);
        assertThat(variant.id()).isEqualTo(11L);
        assertThat(variant.colorName()).isEqualTo("Kem");
        assertThat(variant.colorHex()).isEqualTo("#F5F0E6");
        assertThat(variant.size()).isEqualTo("M");
        assertThat(variant.stock()).isEqualTo(5);
        assertThat(response.claimedAt()).isNull();
        assertThat(response.createdAt()).isEqualTo(CREATED_AT);
        assertThat(response.claimable()).isTrue();
        assertThat(response.notReadyYet()).isFalse();
        assertThat(response.cardTheme()).isEqualTo("1023");

        assertNoPriceField(GiftCardResponse.class);
        assertNoPriceField(GiftVariantResponse.class);
    }

    @Test
    void getGiftCard_prepaidScheduledInFuture_notReadyYetAndNotClaimable() {
        GiftOrder order = prepaidGiftOrder(GiftService.STATUS_PAID_PENDING_CLAIM);
        Instant scheduled = CREATED_AT.plus(2, ChronoUnit.DAYS);
        Instant expires = scheduled.plus(14, ChronoUnit.DAYS);
        order.setScheduledSendAt(scheduled);
        order.setExpiresAt(expires);
        when(giftOrderRepository.findByGiftToken(TOKEN)).thenReturn(Optional.of(order));
        stubCardLookups();

        GiftCardResponse response = service.getGiftCard(TOKEN);

        assertThat(response.status()).isEqualTo(GiftService.STATUS_PAID_PENDING_CLAIM);
        assertThat(response.claimable()).isFalse();
        assertThat(response.notReadyYet()).isTrue();
        assertThat(response.expiresAt()).isEqualTo(expires);
    }

    @Test
    void getGiftCard_missingToken_throws404() {
        when(giftOrderRepository.findByGiftToken("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getGiftCard("missing"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("GIFT_NOT_FOUND");
        verifyNoInteractions(productRepository, productVariantRepository, productImageRepository);
    }

    @Test
    void claimGift_legacyPendingClaim_setsSelectedVariantContactAndStatus() {
        GiftOrder order = giftOrder(GiftService.STATUS_PENDING_CLAIM);
        when(giftOrderRepository.findByGiftTokenForUpdate(TOKEN)).thenReturn(Optional.of(order));
        when(productVariantRepository.findById(11L))
                .thenReturn(Optional.of(variant(11L, PRODUCT_ID, 3, CatalogStatus.ACTIVE)));
        when(giftOrderRepository.save(any(GiftOrder.class))).thenAnswer(inv -> inv.getArgument(0));
        stubCardLookups();
        GiftService serviceAtClaim = serviceAt(CLAIMED_AT);

        ClaimGiftRequest req = new ClaimGiftRequest(11L, " 0901234567 ", " 12 Le Loi, Q1 ");

        GiftCardResponse response = serviceAtClaim.claimGift(TOKEN, req);

        assertThat(order.getSelectedVariantId()).isEqualTo(11L);
        assertThat(order.getRecipientPhone()).isEqualTo("0901234567");
        assertThat(order.getShippingAddress()).isEqualTo("12 Le Loi, Q1");
        assertThat(order.getStatus()).isEqualTo(GiftService.STATUS_CLAIMED);
        assertThat(order.getClaimedAt()).isEqualTo(CLAIMED_AT);
        assertThat(response.status()).isEqualTo(GiftService.STATUS_CLAIMED);
        assertThat(response.claimedAt()).isEqualTo(CLAIMED_AT);
        verify(giftOrderRepository).save(order);
        verifyNoInteractions(catalogApi, orderRepository, eventPublisher);
    }

    @Test
    void claimGift_prepaidPaid_succeedsAfterPriceHikeAndUsesAmountSnapshot() {
        GiftOrder order = prepaidGiftOrder(GiftService.STATUS_PAID_PENDING_CLAIM);
        order.setExpiresAt(CREATED_AT.plus(14, ChronoUnit.DAYS));
        when(giftOrderRepository.findByGiftTokenForUpdate(TOKEN)).thenReturn(Optional.of(order));
        stubCardLookups();
        ProductVariant hikedVariant = variant(11L, PRODUCT_ID, 3, CatalogStatus.ACTIVE, new BigDecimal("2500000"));
        when(inventoryReservationService.lockVariantsInOrder(List.of(11L)))
                .thenReturn(Map.of(11L, hikedVariant));
        when(inventoryReservationService.computeAvailableStock(eq(hikedVariant), isNull(), eq(CREATED_AT)))
                .thenReturn(3);
        Order shadow = shadowOrder();
        when(orderRepository.findByIdForUpdate(SHADOW_ORDER_ID)).thenReturn(Optional.of(shadow));
        when(giftOrderRepository.save(any(GiftOrder.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderItemRepository.save(any(OrderItem.class))).thenAnswer(inv -> inv.getArgument(0));

        ClaimGiftRequest req = new ClaimGiftRequest(11L, " 0901234567 ", " 12 Le Loi, Q1 ");

        GiftCardResponse response = service.claimGift(TOKEN, req);

        assertThat(order.getStatus()).isEqualTo(GiftService.STATUS_CLAIMED);
        assertThat(order.getClaimedAt()).isEqualTo(CREATED_AT);
        assertThat(order.getSelectedVariantId()).isEqualTo(11L);
        assertThat(response.status()).isEqualTo(GiftService.STATUS_CLAIMED);

        verify(catalogApi).decreaseStockOrThrow(
                11L, 1, StockMovementReason.GIFT_CLAIMED, SHADOW_ORDER_CODE, "SYSTEM", null, "Gift claimed: " + TOKEN);

        ArgumentCaptor<OrderItem> itemCaptor = ArgumentCaptor.forClass(OrderItem.class);
        verify(orderItemRepository).save(itemCaptor.capture());
        OrderItem savedItem = itemCaptor.getValue();
        assertThat(savedItem.getOrderId()).isEqualTo(SHADOW_ORDER_ID);
        assertThat(savedItem.getProductId()).isEqualTo(PRODUCT_ID);
        assertThat(savedItem.getVariantId()).isEqualTo(11L);
        assertThat(savedItem.getUnitPrice()).isEqualByComparingTo("1500000");
        assertThat(savedItem.getLineTotal()).isEqualByComparingTo("1500000");
        assertThat(savedItem.getQuantity()).isEqualTo(1);
        assertThat(savedItem.getFulfillmentGroup()).isEqualTo("READY");

        assertThat(shadow.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(shadow.getRecipientPhone()).isEqualTo("0901234567");
        assertThat(shadow.getShippingAddressSnapshot()).isEqualTo("12 Le Loi, Q1");

        ArgumentCaptor<OrderStatusHistory> historyCaptor = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(orderStatusHistoryRepository).save(historyCaptor.capture());
        OrderStatusHistory history = historyCaptor.getValue();
        assertThat(history.getFromStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(history.getToStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(history.getActorType()).isEqualTo(ActorType.SYSTEM);

        ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, org.mockito.Mockito.times(2)).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getAllValues())
                .anySatisfy(e -> assertThat(e).isInstanceOf(OrderStatusChangedEvent.class))
                .anySatisfy(e -> {
                    assertThat(e).isInstanceOf(GiftClaimedEvent.class);
                    GiftClaimedEvent claimed = (GiftClaimedEvent) e;
                    assertThat(claimed.giftOrderId()).isEqualTo(100L);
                    assertThat(claimed.giftToken()).isEqualTo(TOKEN);
                    assertThat(claimed.orderId()).isEqualTo(SHADOW_ORDER_ID);
                    assertThat(claimed.orderCode()).isEqualTo(SHADOW_ORDER_CODE);
                    assertThat(claimed.recipientName()).isEqualTo("Tran Binh");
                });
    }

    @Test
    void claimGift_prepaidNotPaid_throws409GiftNotPaid() {
        GiftOrder order = giftOrder(GiftService.STATUS_PENDING_PAYMENT);
        order.setOrderId(SHADOW_ORDER_ID);
        when(giftOrderRepository.findByGiftTokenForUpdate(TOKEN)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("GIFT_NOT_PAID");
        verifyNoInteractions(catalogApi, orderRepository);
        verify(giftOrderRepository, never()).save(any());
    }

    @Test
    void claimGift_prepaidNotReadyYet_throws409() {
        GiftOrder order = prepaidGiftOrder(GiftService.STATUS_PAID_PENDING_CLAIM);
        order.setScheduledSendAt(CREATED_AT.plus(2, ChronoUnit.DAYS));
        order.setExpiresAt(CREATED_AT.plus(16, ChronoUnit.DAYS));
        when(giftOrderRepository.findByGiftTokenForUpdate(TOKEN)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("GIFT_NOT_READY_YET");
        verify(giftOrderRepository, never()).save(any());
    }

    @Test
    void claimGift_prepaidExpired_throws409() {
        GiftOrder order = prepaidGiftOrder(GiftService.STATUS_PAID_PENDING_CLAIM);
        order.setExpiresAt(CREATED_AT.minus(1, ChronoUnit.DAYS));
        when(giftOrderRepository.findByGiftTokenForUpdate(TOKEN)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("GIFT_EXPIRED");
        verify(giftOrderRepository, never()).save(any());
    }

    @Test
    void claimGift_prepaidVariantOutOfStock_throws409WithoutDeducting() {
        GiftOrder order = prepaidGiftOrder(GiftService.STATUS_PAID_PENDING_CLAIM);
        order.setExpiresAt(CREATED_AT.plus(14, ChronoUnit.DAYS));
        when(giftOrderRepository.findByGiftTokenForUpdate(TOKEN)).thenReturn(Optional.of(order));
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(PRODUCT_ID)))
                .thenReturn(List.of());
        ProductVariant variant = variant(11L, PRODUCT_ID, 1, CatalogStatus.ACTIVE);
        when(inventoryReservationService.lockVariantsInOrder(List.of(11L)))
                .thenReturn(Map.of(11L, variant));
        when(inventoryReservationService.computeAvailableStock(eq(variant), isNull(), eq(CREATED_AT)))
                .thenReturn(0);

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("VARIANT_OUT_OF_STOCK");
        verify(catalogApi, never()).decreaseStockOrThrow(
                anyLong(), anyInt(), any(), anyString(), anyString(), any(), anyString());
        verify(giftOrderRepository, never()).save(any());
    }

    @Test
    void claimGift_alreadyClaimed_throws409() {
        when(giftOrderRepository.findByGiftTokenForUpdate(TOKEN))
                .thenReturn(Optional.of(giftOrder(GiftService.STATUS_CLAIMED)));

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("GIFT_ALREADY_CLAIMED");
        verify(giftOrderRepository, never()).save(any());
        verifyNoInteractions(productVariantRepository);
    }

    @Test
    void claimGift_legacyVariantOutOfStock_throws409() {
        when(giftOrderRepository.findByGiftTokenForUpdate(TOKEN))
                .thenReturn(Optional.of(giftOrder(GiftService.STATUS_PENDING_CLAIM)));
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(PRODUCT_ID)))
                .thenReturn(List.of());
        when(productVariantRepository.findById(11L))
                .thenReturn(Optional.of(variant(11L, PRODUCT_ID, 0, CatalogStatus.ACTIVE)));

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("VARIANT_OUT_OF_STOCK");
        verify(giftOrderRepository, never()).save(any());
    }

    @Test
    void claimGift_legacyVariantFromAnotherProduct_throws409() {
        when(giftOrderRepository.findByGiftTokenForUpdate(TOKEN))
                .thenReturn(Optional.of(giftOrder(GiftService.STATUS_PENDING_CLAIM)));
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(PRODUCT_ID)))
                .thenReturn(List.of());
        when(productVariantRepository.findById(11L))
                .thenReturn(Optional.of(variant(11L, 99L, 3, CatalogStatus.ACTIVE)));

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("VARIANT_OUT_OF_STOCK");
        verify(giftOrderRepository, never()).save(any());
    }

    @Test
    void claimGift_legacyInactiveVariantOrMissing_throws409() {
        when(giftOrderRepository.findByGiftTokenForUpdate(TOKEN))
                .thenReturn(Optional.of(giftOrder(GiftService.STATUS_PENDING_CLAIM)));
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(PRODUCT_ID)))
                .thenReturn(List.of());
        when(productVariantRepository.findById(11L))
                .thenReturn(Optional.of(variant(11L, PRODUCT_ID, 3, CatalogStatus.HIDDEN)));

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("VARIANT_OUT_OF_STOCK");

        when(productVariantRepository.findById(12L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(12L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("VARIANT_OUT_OF_STOCK");
    }

    @Test
    void claimGift_missingToken_throws404() {
        when(giftOrderRepository.findByGiftTokenForUpdate("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.claimGift("missing", new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("GIFT_NOT_FOUND");
    }

    @Test
    void getMyGifts_listsGiftsSentByCallerNewestFirst() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        GiftOrder newest = giftOrder(GiftService.STATUS_CLAIMED);
        newest.setGiftToken("gift_newest");
        GiftOrder older = giftOrder(GiftService.STATUS_PENDING_CLAIM);
        older.setGiftToken("gift_older");
        when(giftOrderRepository.findBySenderUserIdOrderByCreatedAtDescIdDesc(USER_ID))
                .thenReturn(List.of(newest, older));
        when(productRepository.findByIdIn(List.of(PRODUCT_ID))).thenReturn(List.of(product()));

        List<GiftCreatedResponse> result = service.getMyGifts(FIREBASE_UID);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).giftToken()).isEqualTo("gift_newest");
        assertThat(result.get(0).status()).isEqualTo(GiftService.STATUS_CLAIMED);
        assertThat(result.get(1).giftToken()).isEqualTo("gift_older");
        assertThat(result.get(0).productName()).isEqualTo("Áo tweed");
        verify(giftOrderRepository).findBySenderUserIdOrderByCreatedAtDescIdDesc(USER_ID);
    }

    @Test
    void getMyGifts_empty_returnsEmptyWithoutProductLookup() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(giftOrderRepository.findBySenderUserIdOrderByCreatedAtDescIdDesc(USER_ID)).thenReturn(List.of());

        List<GiftCreatedResponse> result = service.getMyGifts(FIREBASE_UID);

        assertThat(result).isEmpty();
        verifyNoInteractions(productRepository);
    }

    @Test
    void listAdminGifts_enrichesProductAndVariantInBatch() {
        GiftOrder claimed = giftOrder(GiftService.STATUS_CLAIMED);
        claimed.setSelectedVariantId(11L);
        claimed.setClaimedAt(CLAIMED_AT);
        GiftOrder pending = giftOrder(GiftService.STATUS_PENDING_CLAIM);
        pending.setGiftToken("gift_pending");
        pending.setId(101L);
        when(giftOrderRepository.findTop100ByOrderByCreatedAtDescIdDesc())
                .thenReturn(List.of(claimed, pending));
        when(productRepository.findByIdIn(List.of(PRODUCT_ID))).thenReturn(List.of(product()));
        when(productVariantRepository.findByIdIn(List.of(11L)))
                .thenReturn(List.of(variant(11L, PRODUCT_ID, 5, CatalogStatus.ACTIVE)));

        List<AdminGiftSummaryResponse> result = service.listAdminGifts(null);

        assertThat(result).hasSize(2);
        AdminGiftSummaryResponse first = result.get(0);
        assertThat(first.id()).isEqualTo(100L);
        assertThat(first.giftToken()).isEqualTo(TOKEN);
        assertThat(first.status()).isEqualTo(GiftService.STATUS_CLAIMED);
        assertThat(first.senderName()).isEqualTo("Nguyen An");
        assertThat(first.productSlug()).isEqualTo("ao-tweed");
        assertThat(first.productTitle()).isEqualTo("Áo tweed");
        assertThat(first.recipientName()).isEqualTo("Tran Binh");
        assertThat(first.selectedColor()).isEqualTo("Kem");
        assertThat(first.selectedSize()).isEqualTo("M");
        assertThat(first.createdAt()).isEqualTo(CREATED_AT);
        assertThat(first.claimedAt()).isEqualTo(CLAIMED_AT);

        AdminGiftSummaryResponse second = result.get(1);
        assertThat(second.selectedColor()).isNull();
        assertThat(second.selectedSize()).isNull();
        assertThat(second.claimedAt()).isNull();

        verify(productRepository).findByIdIn(List.of(PRODUCT_ID));
        verify(productVariantRepository).findByIdIn(List.of(11L));
    }

    @Test
    void listAdminGifts_withStatusFilter_usesFilteredQuery() {
        when(giftOrderRepository.findTop100ByStatusOrderByCreatedAtDescIdDesc(GiftService.STATUS_PENDING_CLAIM))
                .thenReturn(List.of());

        List<AdminGiftSummaryResponse> result = service.listAdminGifts(" PENDING_CLAIM ");

        assertThat(result).isEmpty();
        verifyNoInteractions(productRepository, productVariantRepository);
    }
}
