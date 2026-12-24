package com.snidel.store.restock.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.restock.dto.request.RestockSubscriptionRequest;
import com.snidel.store.restock.dto.response.AdminRestockSubscriptionResponse;
import com.snidel.store.restock.dto.response.RestockSubscriptionResponse;
import com.snidel.store.restock.dto.response.RestockVariantSummaryResponse;
import com.snidel.store.restock.entity.RestockStatus;
import com.snidel.store.restock.entity.RestockSubscription;
import com.snidel.store.restock.repository.RestockSubscriptionRepository;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RestockSubscriptionServiceTest {

    @Mock
    private RestockSubscriptionRepository subscriptionRepository;
    @Mock
    private ProductVariantRepository variantRepository;
    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private RestockSubscriptionService service;

    private static ProductVariant variant() {
        ProductVariant v = ProductVariant.builder()
                .productId(7L)
                .sku("SKU-1")
                .colorName("Black")
                .size("M")
                .price(new java.math.BigDecimal("100000"))
                .stock(0)
                .build();
        v.setId(11L);
        return v;
    }

    private static Product product() {
        Product p = Product.builder()
                .categoryId(1L)
                .name("Áo tweed greige")
                .slug("ao-tweed-greige")
                .basePrice(new BigDecimal("1000000"))
                .status(CatalogStatus.ACTIVE)
                .build();
        p.setId(7L);
        return p;
    }

    private static RestockSubscription waiting(long id, String email) {
        RestockSubscription s = RestockSubscription.builder()
                .productId(7L).variantId(11L).email(email).build();
        s.setId(id);
        return s;
    }

    @Test
    void subscribe_createsNewWaitingSubscription() {
        when(variantRepository.findById(11L)).thenReturn(Optional.of(variant()));
        when(subscriptionRepository.findByVariantIdAndEmail(11L, "a@snidel.vn")).thenReturn(Optional.empty());
        when(subscriptionRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        RestockSubscriptionResponse res = service.subscribe(new RestockSubscriptionRequest(11L, " A@snidel.vn "));

        assertThat(res.email()).isEqualTo("a@snidel.vn");
        assertThat(res.status()).isEqualTo(RestockStatus.WAITING);
        assertThat(res.productId()).isEqualTo(7L);
        assertThat(res.variantId()).isEqualTo(11L);
        verify(subscriptionRepository).saveAndFlush(any());
    }

    @Test
    void subscribe_duplicate_returnsExistingWithoutInsert() {
        when(variantRepository.findById(11L)).thenReturn(Optional.of(variant()));
        RestockSubscription existing = RestockSubscription.builder()
                .productId(7L).variantId(11L).email("a@snidel.vn").build();
        existing.setId(99L);
        when(subscriptionRepository.findByVariantIdAndEmail(11L, "a@snidel.vn")).thenReturn(Optional.of(existing));

        RestockSubscriptionResponse res = service.subscribe(new RestockSubscriptionRequest(11L, "a@snidel.vn"));

        assertThat(res.id()).isEqualTo(99L);
        assertThat(res.status()).isEqualTo(RestockStatus.WAITING);
        verify(subscriptionRepository, never()).saveAndFlush(any());
    }

    @Test
    void subscribe_unknownVariant_throws404() {
        when(variantRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.subscribe(new RestockSubscriptionRequest(404L, "a@snidel.vn")))
                .isInstanceOf(NotFoundException.class);

        verify(subscriptionRepository, never()).saveAndFlush(any());
    }

    @Test
    void listAdminSubscriptions_hydratesProductAndVariant() {
        when(subscriptionRepository.findAllByOrderByCreatedAtDescIdDesc())
                .thenReturn(List.of(waiting(1L, "a@snidel.vn")));
        when(variantRepository.findByIdIn(List.of(11L))).thenReturn(List.of(variant()));
        when(productRepository.findByIdIn(List.of(7L))).thenReturn(List.of(product()));

        List<AdminRestockSubscriptionResponse> result = service.listAdminSubscriptions(null);

        assertThat(result).hasSize(1);
        AdminRestockSubscriptionResponse row = result.get(0);
        assertThat(row.productName()).isEqualTo("Áo tweed greige");
        assertThat(row.productSlug()).isEqualTo("ao-tweed-greige");
        assertThat(row.sku()).isEqualTo("SKU-1");
        assertThat(row.colorName()).isEqualTo("Black");
        assertThat(row.size()).isEqualTo("M");
        assertThat(row.currentStock()).isZero();
        assertThat(row.email()).isEqualTo("a@snidel.vn");
        assertThat(row.status()).isEqualTo(RestockStatus.WAITING);
    }

    @Test
    void listAdminSubscriptions_withStatusFilter_usesFilteredQuery() {
        when(subscriptionRepository.findByStatusOrderByCreatedAtDescIdDesc(RestockStatus.WAITING))
                .thenReturn(List.of(waiting(1L, "a@snidel.vn")));
        when(variantRepository.findByIdIn(List.of(11L))).thenReturn(List.of(variant()));
        when(productRepository.findByIdIn(List.of(7L))).thenReturn(List.of(product()));

        List<AdminRestockSubscriptionResponse> result = service.listAdminSubscriptions(RestockStatus.WAITING);

        assertThat(result).hasSize(1);
        verify(subscriptionRepository).findByStatusOrderByCreatedAtDescIdDesc(RestockStatus.WAITING);
    }

    @Test
    void summarizeWaitingByVariant_preservesWaitingCountOrder() {
        when(subscriptionRepository.countByVariantIdForStatus(RestockStatus.WAITING))
                .thenReturn(List.<Object[]>of(new Object[]{11L, 3L}));
        when(variantRepository.findByIdIn(List.of(11L))).thenReturn(List.of(variant()));
        when(productRepository.findByIdIn(List.of(7L))).thenReturn(List.of(product()));

        List<RestockVariantSummaryResponse> result = service.summarizeWaitingByVariant();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).variantId()).isEqualTo(11L);
        assertThat(result.get(0).waitingCount()).isEqualTo(3L);
        assertThat(result.get(0).productName()).isEqualTo("Áo tweed greige");
        assertThat(result.get(0).size()).isEqualTo("M");
        assertThat(result.get(0).currentStock()).isZero();
    }

    @Test
    void summarizeWaitingByVariant_empty_returnsEmptyList() {
        when(subscriptionRepository.countByVariantIdForStatus(RestockStatus.WAITING)).thenReturn(List.of());

        assertThat(service.summarizeWaitingByVariant()).isEmpty();
    }

    @Test
    void notifySubscription_marksWaitingAsNotified() {
        RestockSubscription sub = waiting(1L, "a@snidel.vn");
        when(subscriptionRepository.findById(1L)).thenReturn(Optional.of(sub));
        when(variantRepository.findById(11L)).thenReturn(Optional.of(variant()));
        when(productRepository.findById(7L)).thenReturn(Optional.of(product()));
        when(subscriptionRepository.save(sub)).thenReturn(sub);

        AdminRestockSubscriptionResponse res = service.notifySubscription(1L);

        assertThat(res.status()).isEqualTo(RestockStatus.NOTIFIED);
        assertThat(res.notifiedAt()).isNotNull();
        verify(subscriptionRepository).save(sub);
    }

    @Test
    void notifySubscription_alreadyNotified_doesNotResave() {
        RestockSubscription sub = waiting(1L, "a@snidel.vn");
        sub.setStatus(RestockStatus.NOTIFIED);
        when(subscriptionRepository.findById(1L)).thenReturn(Optional.of(sub));
        when(variantRepository.findById(11L)).thenReturn(Optional.of(variant()));
        when(productRepository.findById(7L)).thenReturn(Optional.of(product()));

        AdminRestockSubscriptionResponse res = service.notifySubscription(1L);

        assertThat(res.status()).isEqualTo(RestockStatus.NOTIFIED);
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void notifySubscription_unknown_throws404() {
        when(subscriptionRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.notifySubscription(404L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void notifyVariant_marksAllWaitingRowsNotified() {
        RestockSubscription first = waiting(1L, "a@snidel.vn");
        RestockSubscription second = waiting(2L, "b@snidel.vn");
        when(subscriptionRepository.findByVariantIdAndStatus(11L, RestockStatus.WAITING))
                .thenReturn(List.of(first, second));
        when(variantRepository.findById(11L)).thenReturn(Optional.of(variant()));
        when(productRepository.findById(7L)).thenReturn(Optional.of(product()));
        when(subscriptionRepository.saveAll(anyCollection())).thenAnswer(inv -> inv.getArgument(0));

        List<AdminRestockSubscriptionResponse> result = service.notifyVariant(11L);

        assertThat(result).hasSize(2);
        assertThat(result).allMatch(r -> r.status() == RestockStatus.NOTIFIED && r.notifiedAt() != null);
        assertThat(first.getStatus()).isEqualTo(RestockStatus.NOTIFIED);
        assertThat(second.getStatus()).isEqualTo(RestockStatus.NOTIFIED);
    }

    @Test
    void notifyVariant_noWaitingRows_returnsEmptyWithoutSaving() {
        when(subscriptionRepository.findByVariantIdAndStatus(11L, RestockStatus.WAITING)).thenReturn(List.of());

        assertThat(service.notifyVariant(11L)).isEmpty();
        verify(subscriptionRepository, never()).saveAll(anyCollection());
    }

    @Test
    void notifyWaitingForVariant_bestEffortMarksNotifiedAndReturnsCount() {
        RestockSubscription sub = waiting(1L, "a@snidel.vn");
        when(subscriptionRepository.findByVariantIdAndStatus(11L, RestockStatus.WAITING))
                .thenReturn(List.of(sub));
        when(variantRepository.findById(11L)).thenReturn(Optional.of(variant()));
        when(productRepository.findById(7L)).thenReturn(Optional.of(product()));
        when(subscriptionRepository.saveAll(anyCollection())).thenAnswer(inv -> inv.getArgument(0));

        int count = service.notifyWaitingForVariant(11L);

        assertThat(count).isEqualTo(1);
        assertThat(sub.getStatus()).isEqualTo(RestockStatus.NOTIFIED);
        assertThat(sub.getNotifiedAt()).isNotNull();
    }

    @Test
    void notifyWaitingForVariant_repositoryFailure_returnsZeroWithoutThrowing() {
        when(subscriptionRepository.findByVariantIdAndStatus(11L, RestockStatus.WAITING))
                .thenThrow(new RuntimeException("db down"));

        assertThat(service.notifyWaitingForVariant(11L)).isZero();
    }

    @Test
    void notifyWaitingForVariant_nullVariant_returnsZero() {
        assertThat(service.notifyWaitingForVariant(null)).isZero();
    }
}
