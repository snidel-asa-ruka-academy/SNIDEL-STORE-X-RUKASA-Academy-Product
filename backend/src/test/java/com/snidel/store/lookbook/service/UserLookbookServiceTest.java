package com.snidel.store.lookbook.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.domain.EditLabel;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.identity.entity.User;
import com.snidel.store.identity.repository.UserRepository;
import com.snidel.store.lookbook.dto.request.CreateLookbookRequest;
import com.snidel.store.lookbook.dto.response.AdminLookbookResponse;
import com.snidel.store.lookbook.dto.response.LookbookResponse;
import com.snidel.store.lookbook.entity.UserLookbook;
import com.snidel.store.lookbook.entity.UserLookbookItem;
import com.snidel.store.lookbook.repository.LookbookReferralRepository;
import com.snidel.store.lookbook.repository.UserLookbookItemRepository;
import com.snidel.store.lookbook.repository.UserLookbookRepository;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserLookbookServiceTest {

    private static final String FIREBASE_UID = "fire-uid-1";
    private static final long USER_ID = 7L;
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private UserLookbookRepository lookbookRepository;
    @Mock
    private UserLookbookItemRepository itemRepository;
    @Mock
    private LookbookReferralRepository lookbookReferralRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductImageRepository productImageRepository;
    @Mock
    private IdentityApi identityApi;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserLookbookService service;

    private static AuthenticatedUser user() {
        return new AuthenticatedUser(USER_ID, FIREBASE_UID, "an@example.com", "Nguyen An", "CUSTOMER", false);
    }

    private static Product product(long id, String slug, String price) {
        Product product = Product.builder()
                .categoryId(1L)
                .name("Product " + id)
                .slug(slug)
                .editionCode("1023")
                .editLabel(EditLabel.ASA_EDIT)
                .basePrice(new BigDecimal(price))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(id);
        return product;
    }

    private static UserLookbook lookbook(boolean isPublic) {
        UserLookbook lookbook = UserLookbook.builder()
                .userId(USER_ID)
                .shareSlug("my-select-abc123")
                .title("My Select")
                .description("desc")
                .editionCode("1023")
                .isPublic(isPublic)
                .build();
        lookbook.setId(50L);
        lookbook.setCreatedAt(CREATED_AT);
        lookbook.setViewCount(3);
        return lookbook;
    }

    private static UserLookbookItem item(long lookbookId, long productId, int order, String note) {
        return UserLookbookItem.builder()
                .lookbookId(lookbookId)
                .productId(productId)
                .displayOrder(order)
                .note(note)
                .build();
    }

    @Test
    void create_rejectsFewerThanTwoProducts() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        CreateLookbookRequest req = new CreateLookbookRequest("My Select", null, "1023", List.of(1L), null);

        assertThatThrownBy(() -> service.create(FIREBASE_UID, req))
                .isInstanceOf(BadRequestException.class)
                .extracting("code").isEqualTo("LOOKBOOK_INVALID_ITEM_COUNT");
        verifyNoInteractions(productRepository, lookbookRepository, itemRepository);
    }

    @Test
    void create_rejectsMoreThanSixProducts() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        CreateLookbookRequest req = new CreateLookbookRequest(
                "My Select", null, "1023", List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L), null);

        assertThatThrownBy(() -> service.create(FIREBASE_UID, req))
                .isInstanceOf(BadRequestException.class)
                .extracting("code").isEqualTo("LOOKBOOK_INVALID_ITEM_COUNT");
    }

    @Test
    void create_rejectsDuplicateProductIds() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        CreateLookbookRequest req = new CreateLookbookRequest("My Select", null, "1023", List.of(1L, 1L), null);

        assertThatThrownBy(() -> service.create(FIREBASE_UID, req))
                .isInstanceOf(BadRequestException.class)
                .extracting("code").isEqualTo("LOOKBOOK_DUPLICATE_PRODUCT");
    }

    @Test
    void create_rejectsMissingOrInactiveProduct() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        Product hidden = product(2L, "hidden", "500000");
        hidden.setStatus(CatalogStatus.HIDDEN);
        when(productRepository.findByIdIn(List.of(1L, 2L)))
                .thenReturn(List.of(product(1L, "p1", "1000000"), hidden));
        CreateLookbookRequest req = new CreateLookbookRequest("My Select", null, "1023", List.of(1L, 2L), null);

        assertThatThrownBy(() -> service.create(FIREBASE_UID, req))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("PRODUCT_NOT_FOUND");
        verify(lookbookRepository, never()).save(any());
    }

    @Test
    void create_persistsLookbookAndItems() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findByIdIn(List.of(1L, 2L)))
                .thenReturn(List.of(product(1L, "p1", "1000000"), product(2L, "p2", "2500000")));
        when(lookbookRepository.existsByShareSlug(anyString())).thenReturn(false);
        when(lookbookRepository.save(any(UserLookbook.class))).thenAnswer(inv -> {
            UserLookbook saved = inv.getArgument(0);
            saved.setId(50L);
            saved.setCreatedAt(CREATED_AT);
            return saved;
        });
        when(itemRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(1L, 2L)))
                .thenReturn(List.of(ProductImage.builder().productId(1L).imageUrl("https://cdn/1.jpg").isPrimary(true).build()));

        CreateLookbookRequest req = new CreateLookbookRequest(
                "Bộ sưu tập mùa thu", "  mô tả  ", "1023", List.of(1L, 2L), Map.of(2L, "chân váy đẹp"));

        LookbookResponse response = service.create(FIREBASE_UID, req);

        assertThat(response.shareSlug()).startsWith("bo-suu-tap-mua-thu-");
        assertThat(response.description()).isEqualTo("mô tả");
        assertThat(response.creatorName()).isEqualTo("Nguyen An");
        assertThat(response.totalPrice()).isEqualByComparingTo("3500000");
        assertThat(response.items()).hasSize(2);
        assertThat(response.items().get(0).displayOrder()).isZero();
        assertThat(response.items().get(0).primaryImageUrl()).isEqualTo("https://cdn/1.jpg");
        assertThat(response.items().get(1).note()).isEqualTo("chân váy đẹp");
        assertThat(response.items().get(1).primaryImageUrl()).isNull();

        ArgumentCaptor<List<UserLookbookItem>> captor = ArgumentCaptor.forClass(List.class);
        verify(itemRepository).saveAll(captor.capture());
        assertThat(captor.getValue()).hasSize(2);
    }

    @Test
    void getMine_listsUserLookbooks() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByUserIdOrderByCreatedAtDescIdDesc(USER_ID)).thenReturn(List.of(lookbook(true)));
        when(itemRepository.findByLookbookIdInOrderByLookbookIdAscDisplayOrderAscIdAsc(List.of(50L)))
                .thenReturn(List.of(item(50L, 1L, 0, null), item(50L, 2L, 1, "note")));
        when(productRepository.findByIdIn(List.of(1L, 2L)))
                .thenReturn(List.of(product(1L, "p1", "1000000"), product(2L, "p2", "2000000")));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(1L, 2L)))
                .thenReturn(List.of());
        when(lookbookReferralRepository.countByLookbookId(50L)).thenReturn(4L);

        List<LookbookResponse> result = service.getMine(FIREBASE_UID);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).totalPrice()).isEqualByComparingTo("3000000");
        assertThat(result.get(0).viewCount()).isEqualTo(3);
        assertThat(result.get(0).referralCount()).isEqualTo(4L);
    }

    @Test
    void getByShareSlug_incrementsViewCountAndReturnsPublicLookbook() {
        UserLookbook lookbook = lookbook(true);
        when(lookbookRepository.findByShareSlug("my-select-abc123")).thenReturn(Optional.of(lookbook));
        when(itemRepository.findByLookbookIdOrderByDisplayOrderAscIdAsc(50L))
                .thenReturn(List.of(item(50L, 1L, 0, null)));
        when(productRepository.findByIdIn(List.of(1L))).thenReturn(List.of(product(1L, "p1", "1000000")));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(1L)))
                .thenReturn(List.of());
        User creator = User.builder().firebaseUid("fire-uid-1").email("an@example.com").fullName("Nguyen An").build();
        creator.setId(USER_ID);
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(creator));
        when(lookbookReferralRepository.countByLookbookId(50L)).thenReturn(2L);

        LookbookResponse response = service.getByShareSlug("my-select-abc123");

        verify(lookbookRepository).incrementViewCount(50L);
        assertThat(response.viewCount()).isEqualTo(4);
        assertThat(response.creatorName()).isEqualTo("Nguyen An");
        assertThat(response.items()).hasSize(1);
        assertThat(response.referralCount()).isEqualTo(2L);
    }

    @Test
    void getByShareSlug_privateLookbook_returns404WithoutIncrement() {
        when(lookbookRepository.findByShareSlug("my-select-abc123")).thenReturn(Optional.of(lookbook(false)));

        assertThatThrownBy(() -> service.getByShareSlug("my-select-abc123"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("LOOKBOOK_NOT_FOUND");
        verify(lookbookRepository, never()).incrementViewCount(any());
    }

    @Test
    void getByShareSlug_missing_returns404() {
        when(lookbookRepository.findByShareSlug("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getByShareSlug("missing"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("LOOKBOOK_NOT_FOUND");
    }

    @Test
    void delete_owner_removesLookbookAndItems() {
        UserLookbook lookbook = lookbook(true);
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByIdAndUserId(50L, USER_ID)).thenReturn(Optional.of(lookbook));

        service.delete(FIREBASE_UID, 50L);

        verify(itemRepository).deleteByLookbookId(50L);
        verify(lookbookRepository).delete(lookbook);
    }

    @Test
    void delete_notOwner_returns404() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(lookbookRepository.findByIdAndUserId(50L, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(FIREBASE_UID, 50L))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("LOOKBOOK_NOT_FOUND");
        verify(lookbookRepository, never()).delete(any());
        verify(itemRepository, never()).deleteByLookbookId(any());
    }

    @Test
    void listAdminLookbooks_usesGroupedCounts() {
        UserLookbook first = lookbook(true);
        UserLookbook second = lookbook(false);
        second.setId(51L);
        when(lookbookRepository.findAllByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(first, second));
        User creator = User.builder().firebaseUid("fire-uid-1").email("an@example.com").fullName("Nguyen An").build();
        creator.setId(USER_ID);
        when(userRepository.findAllById(List.of(USER_ID))).thenReturn(List.of(creator));
        when(itemRepository.countGroupedByLookbookIdIn(List.of(50L, 51L)))
                .thenReturn(List.<Object[]>of(new Object[]{50L, 3L}, new Object[]{51L, 0L}));
        when(lookbookReferralRepository.countGroupedByLookbookIdIn(List.of(50L, 51L)))
                .thenReturn(List.<Object[]>of(new Object[]{50L, 4L}));

        List<AdminLookbookResponse> result = service.listAdminLookbooks();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).itemCount()).isEqualTo(3L);
        assertThat(result.get(0).referralCount()).isEqualTo(4L);
        assertThat(result.get(1).itemCount()).isZero();
        assertThat(result.get(1).referralCount()).isZero();
        verify(itemRepository).countGroupedByLookbookIdIn(List.of(50L, 51L));
        verify(lookbookReferralRepository).countGroupedByLookbookIdIn(List.of(50L, 51L));
        verify(itemRepository, never()).countByLookbookId(any());
        verify(lookbookReferralRepository, never()).countByLookbookId(any());
    }

    @Test
    void slugify_handlesVietnameseAndEmptyInput() {
        assertThat(UserLookbookService.slugify("Bộ sưu tập Đông 2026")).isEqualTo("bo-suu-tap-dong-2026");
        assertThat(UserLookbookService.slugify("!!!")).isEqualTo("my-select");
    }
}
