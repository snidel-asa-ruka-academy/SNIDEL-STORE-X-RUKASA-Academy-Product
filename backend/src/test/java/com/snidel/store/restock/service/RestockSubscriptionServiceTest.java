package com.snidel.store.restock.service;

import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.restock.dto.request.RestockSubscriptionRequest;
import com.snidel.store.restock.dto.response.RestockSubscriptionResponse;
import com.snidel.store.restock.entity.RestockStatus;
import com.snidel.store.restock.entity.RestockSubscription;
import com.snidel.store.restock.repository.RestockSubscriptionRepository;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RestockSubscriptionServiceTest {

    @Mock
    private RestockSubscriptionRepository subscriptionRepository;
    @Mock
    private ProductVariantRepository variantRepository;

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
}
