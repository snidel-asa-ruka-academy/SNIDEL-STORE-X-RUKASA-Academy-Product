import React, { useState } from "react";
import { Pressable, ScrollView, Text, View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { useRouter } from "expo-router";
import { Gift, Sparkles, TicketPercent, Trash2 } from "lucide-react-native";
import {
  Badge,
  Button,
  DashedDivider,
  GarmentArtwork,
  ProductCard,
  QuantityStepper,
  StateView,
  TopBar,
} from "@/components/ui";
import { useAuthStore } from "@/features/auth";
import {
  useCartQuery,
  useClearCartMutation,
  useGuestCartStore,
  useRemoveCartItemMutation,
  useUpdateCartItemMutation,
} from "@/features/cart";
import {
  formatEditDisplay,
  resolveProductImageSource,
  resolveProductTone,
  useProductsQuery,
} from "@/features/catalog";
import { useEvaluatePromotionsQuery } from "@/features/promotions";
import {
  pickTeaserVoucher,
  useActiveVouchersQuery,
} from "@/features/voucher";
import { formatVnd } from "@/lib/format";
import { isApiError } from "@/types/problemDetail";
import { colors } from "@/theme";

interface UnifiedCartRow {
  rowKey: string;
  itemId?: number;
  variantId: number;
  productName: string;
  productSlug: string;
  colorName: string;
  colorHex?: string | null;
  size: string;
  imageUrl?: string | null;
  unitPrice: number;
  quantity: number;
  availableStock: number;
}

export default function CartScreen() {
  const router = useRouter();
  const profile = useAuthStore((s) => s.profile);

  const cartQuery = useCartQuery(Boolean(profile));
  const updateMutation = useUpdateCartItemMutation();
  const removeMutation = useRemoveCartItemMutation();
  const clearMutation = useClearCartMutation();

  const guestItems = useGuestCartStore((s) => s.items);
  const updateGuestQty = useGuestCartStore((s) => s.updateQuantity);
  const removeGuestItem = useGuestCartStore((s) => s.removeItem);
  const clearGuestCart = useGuestCartStore((s) => s.clear);

  const recommendedQuery = useProductsQuery({
    page: 0,
    size: 2,
    sort: "createdAt,desc",
  });

  const [actionError, setActionError] = useState<string | null>(null);

  const rows: UnifiedCartRow[] = profile
    ? (cartQuery.data?.items ?? []).map((item) => ({
        rowKey: `member-${item.id}`,
        itemId: item.id,
        variantId: item.variantId,
        productName: item.productName,
        productSlug: item.productSlug,
        colorName: item.colorName,
        size: item.size,
        imageUrl: item.imageUrl,
        unitPrice: item.unitPrice,
        quantity: item.quantity,
        availableStock: item.availableStock,
      }))
    : guestItems.map((item) => ({
        rowKey: `guest-${item.variantId}`,
        variantId: item.variantId,
        productName: item.productName,
        productSlug: item.productSlug,
        colorName: item.colorName,
        colorHex: item.colorHex,
        size: item.size,
        imageUrl: item.imageUrl,
        unitPrice: item.unitPrice,
        quantity: item.quantity,
        availableStock: item.availableStock,
      }));

  const totalQuantity = profile
    ? (cartQuery.data?.totalQuantity ?? 0)
    : rows.reduce((sum, item) => sum + item.quantity, 0);

  const subtotal = profile
    ? (cartQuery.data?.subtotal ?? 0)
    : rows.reduce((sum, item) => sum + item.unitPrice * item.quantity, 0);

  const shippingFee = subtotal >= 2000000 || subtotal === 0 ? 0 : 30000;

  const promotionItems = rows.map((row) => ({
    variantId: row.variantId,
    quantity: row.quantity,
  }));
  const promotionsQuery = useEvaluatePromotionsQuery(promotionItems, rows.length > 0);
  const promotionData = rows.length > 0 ? promotionsQuery.data : undefined;
  const bundleDiscount = promotionData?.totalBundleDiscount ?? 0;
  const upcomingGwp = promotionData?.upcomingGwp ?? null;
  const gwpProgressPct =
    upcomingGwp && upcomingGwp.minOrderAmount > 0
      ? Math.max(
          0,
          Math.min(
            100,
            Math.round(
              ((upcomingGwp.minOrderAmount - upcomingGwp.remainingAmount) /
                upcomingGwp.minOrderAmount) *
                100,
            ),
          ),
        )
      : 0;
  const totalAmount = Math.max(0, subtotal + shippingFee - bundleDiscount);

  const vouchersQuery = useActiveVouchersQuery(subtotal, rows.length > 0);
  const teaserVoucher = pickTeaserVoucher(vouchersQuery.data ?? []);

  const handleUpdateQty = async (row: UnifiedCartRow, qty: number) => {
    setActionError(null);
    if (profile && row.itemId !== undefined) {
      try {
        await updateMutation.mutateAsync({ itemId: row.itemId, body: { quantity: qty } });
      } catch (error) {
        setActionError(
          isApiError(error) ? error.detail : "Không thể cập nhật số lượng.",
        );
        void cartQuery.refetch();
      }
      return;
    }
    updateGuestQty(row.variantId, qty);
  };

  const handleRemove = async (row: UnifiedCartRow) => {
    setActionError(null);
    if (profile && row.itemId !== undefined) {
      try {
        await removeMutation.mutateAsync(row.itemId);
      } catch (error) {
        setActionError(
          isApiError(error) ? error.detail : "Không thể xóa sản phẩm khỏi giỏ.",
        );
      }
      return;
    }
    removeGuestItem(row.variantId);
  };

  const handleClearAll = async () => {
    setActionError(null);
    if (profile) {
      try {
        await clearMutation.mutateAsync();
      } catch (error) {
        setActionError(
          isApiError(error) ? error.detail : "Không thể làm trống giỏ hàng.",
        );
      }
      return;
    }
    clearGuestCart();
  };

  const recommended = recommendedQuery.data?.items ?? [];

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
      <TopBar title="SNIDEL" leftMode="back" bagCount={totalQuantity} />

      <ScrollView
        showsVerticalScrollIndicator={false}
        contentContainerStyle={{ paddingBottom: 28, gap: 16 }}
      >
        <View style={{ paddingHorizontal: 16, gap: 10 }}>
          <View className="flex-row items-center justify-between">
            <Text className="font-display text-2xl text-charcoal">
              Giỏ hàng ({rows.length})
            </Text>
            {rows.length > 0 ? (
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Xóa tất cả giỏ hàng"
                onPress={() => void handleClearAll()}
                style={{ minHeight: 44, justifyContent: "center" }}
              >
                <Text className="font-sans text-xs text-mocha">Xóa tất cả</Text>
              </Pressable>
            ) : null}
          </View>

          {!profile ? (
            <View
              style={{
                borderRadius: 18,
                backgroundColor: colors.cream,
                borderWidth: 1,
                borderColor: colors.border,
                padding: 12,
                flexDirection: "row",
                alignItems: "center",
                justifyContent: "space-between",
                gap: 10,
              }}
            >
              <Text className="flex-1 font-sans text-xs leading-5 text-mocha">
                Bạn đang mua sắm với tư cách Khách. Đăng nhập để đồng bộ giỏ hàng.
              </Text>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Đăng nhập đồng bộ giỏ hàng"
                onPress={() => router.push("/auth")}
                style={{ minHeight: 36, justifyContent: "center" }}
              >
                <Text className="font-sans text-xs text-charcoal underline">
                  Đăng nhập
                </Text>
              </Pressable>
            </View>
          ) : null}

          {subtotal >= 2000000 ? (
            <Badge label="Miễn phí vận chuyển cho đơn từ 2.000.000 ₫" tone="mint" />
          ) : null}

          {rows.length > 0 && vouchersQuery.isLoading ? (
            <View
              style={{
                borderRadius: 16,
                backgroundColor: colors.cream,
                borderWidth: 1,
                borderColor: colors.border,
                paddingHorizontal: 12,
                paddingVertical: 10,
              }}
            >
              <Text className="font-sans text-xs text-mocha">
                Đang tìm ưu đãi phù hợp...
              </Text>
            </View>
          ) : teaserVoucher ? (
            <View
              accessible
              accessibilityLabel={
                teaserVoucher.eligible
                  ? `Ưu đãi khả dụng: ${teaserVoucher.title}`
                  : `Thêm ${formatVnd(teaserVoucher.shortfall)} để dùng mã ${teaserVoucher.code}`
              }
              style={{
                flexDirection: "row",
                alignItems: "center",
                gap: 10,
                borderRadius: 16,
                backgroundColor: colors.cream,
                borderWidth: 1,
                borderColor: colors.border,
                paddingHorizontal: 12,
                paddingVertical: 10,
              }}
            >
              <TicketPercent size={18} color={colors.charcoal} strokeWidth={1.75} />
              <View style={{ flex: 1, gap: 2 }}>
                <Text className="font-sans text-xs text-charcoal" numberOfLines={1}>
                  {teaserVoucher.eligible
                    ? teaserVoucher.title
                    : `Thêm ${formatVnd(teaserVoucher.shortfall)} để dùng mã ${teaserVoucher.code}`}
                </Text>
                <Text className="font-sans text-xs text-mocha" numberOfLines={1}>
                  {teaserVoucher.eligible
                    ? teaserVoucher.discountType === "FREESHIP" || teaserVoucher.estimatedDiscount <= 0
                      ? `Mã ${teaserVoucher.code} · Miễn phí vận chuyển`
                      : `Mã ${teaserVoucher.code} · Giảm ${formatVnd(teaserVoucher.estimatedDiscount)}`
                    : teaserVoucher.title}
                </Text>
              </View>
            </View>
          ) : null}

          {promotionData &&
          (promotionData.appliedBundles.length > 0 ||
            promotionData.gwpGifts.length > 0 ||
            upcomingGwp != null) ? (
            <View
              accessible
              accessibilityLabel="Ưu đãi combo và quà tặng kèm"
              style={{
                borderRadius: 16,
                backgroundColor: colors.cream,
                borderWidth: 1,
                borderColor: colors.border,
                paddingHorizontal: 12,
                paddingVertical: 10,
                gap: 8,
              }}
            >
              {promotionData.appliedBundles.map((bundle) => (
                <View
                  key={bundle.code}
                  className="flex-row items-center gap-2"
                >
                  <Sparkles size={16} color={colors.charcoal} strokeWidth={1.75} />
                  <Text className="flex-1 font-sans text-xs text-charcoal" numberOfLines={1}>
                    {bundle.name}
                  </Text>
                  <Text className="font-sans text-xs text-success">
                    -{formatVnd(bundle.discountAmount)}
                  </Text>
                </View>
              ))}
              {promotionData.gwpGifts.map((gift) => (
                <View
                  key={`${gift.ruleCode}-${gift.variantId}`}
                  className="flex-row items-center gap-2"
                >
                  <Gift size={16} color={colors.charcoal} strokeWidth={1.75} />
                  <View style={{ flex: 1, gap: 2 }}>
                    <Text className="font-sans text-xs text-charcoal" numberOfLines={1}>
                      Quà tặng: {gift.productName}
                    </Text>
                    <Text className="font-sans text-xs text-mocha" numberOfLines={1}>
                      {gift.ruleName} · x{gift.quantity}
                    </Text>
                  </View>
                </View>
              ))}
              {promotionData.gwpGifts.length === 0 && upcomingGwp ? (
                <View style={{ gap: 6 }}>
                  <Text className="font-sans text-xs text-charcoal">
                    Còn {formatVnd(upcomingGwp.remainingAmount)} để nhận quà tặng{" "}
                    {upcomingGwp.ruleName}
                  </Text>
                  <View
                    style={{
                      height: 6,
                      borderRadius: 9999,
                      backgroundColor: colors.beige,
                      overflow: "hidden",
                    }}
                  >
                    <View
                      style={{
                        width: `${gwpProgressPct}%`,
                        height: "100%",
                        backgroundColor: colors.charcoal,
                      }}
                    />
                  </View>
                </View>
              ) : null}
            </View>
          ) : null}

          {actionError ? (
            <View
              style={{
                borderRadius: 16,
                backgroundColor: "#FDF2F3",
                borderWidth: 1,
                borderColor: colors.error,
                padding: 12,
              }}
            >
              <Text className="font-sans text-xs text-danger">{actionError}</Text>
            </View>
          ) : null}

          {profile && cartQuery.isLoading ? (
            <StateView kind="loading" title="Đang tải giỏ hàng..." />
          ) : profile && cartQuery.isError ? (
            <StateView
              kind="error"
              title="Không tải được giỏ hàng"
              message={
                isApiError(cartQuery.error)
                  ? cartQuery.error.detail
                  : "Vui lòng kiểm tra kết nối và thử lại."
              }
              actionLabel="Thử lại"
              onAction={() => void cartQuery.refetch()}
            />
          ) : rows.length === 0 ? (
            <StateView
              kind="empty"
              title="Giỏ hàng đang trống"
              message="Thêm sản phẩm yêu thích từ cửa hàng để bắt đầu đặt hàng."
              actionLabel="Khám phá cửa hàng"
              onAction={() => router.push("/")}
            />
          ) : (
            <View style={{ gap: 12 }}>
              {rows.map((item) => (
                <View
                  key={item.rowKey}
                  style={{
                    flexDirection: "row",
                    backgroundColor: "#FFFFFF",
                    borderRadius: 20,
                    borderWidth: 1,
                    borderColor: colors.border,
                    padding: 12,
                    gap: 12,
                  }}
                >
                  <Pressable
                    accessibilityRole="button"
                    accessibilityLabel={`Xem ${item.productName}`}
                    onPress={() =>
                      router.push({
                        pathname: "/product/[slug]",
                        params: { slug: item.productSlug },
                      })
                    }
                    style={{ width: 92 }}
                  >
                    <GarmentArtwork
                      source={resolveProductImageSource(item.productSlug, item.imageUrl)}
                      tone={resolveProductTone(item.productSlug)}
                      aspectRatio={3 / 3.6}
                      borderRadius={16}
                      compact
                    />
                  </Pressable>

                  <View style={{ flex: 1, justifyContent: "space-between", gap: 6 }}>
                    <View className="flex-row items-start justify-between gap-2">
                      <View style={{ flex: 1 }}>
                        <Text className="font-sans text-sm text-charcoal" numberOfLines={2}>
                          {item.productName}
                        </Text>
                        <Text className="mt-0.5 font-sans text-xs text-mocha">
                          {item.colorName} · Size {item.size}
                        </Text>
                      </View>
                      <Pressable
                        accessibilityRole="button"
                        accessibilityLabel={`Xóa ${item.productName}`}
                        onPress={() => void handleRemove(item)}
                        style={{ minWidth: 36, minHeight: 36, alignItems: "center", justifyContent: "center" }}
                      >
                        <Trash2 size={16} color={colors.mocha} strokeWidth={1.75} />
                      </Pressable>
                    </View>

                    <View className="flex-row items-center gap-2">
                      {item.colorHex ? (
                        <View
                          style={{
                            width: 14,
                            height: 14,
                            borderRadius: 9999,
                            backgroundColor: item.colorHex,
                            borderWidth: 1,
                            borderColor: colors.border,
                          }}
                        />
                      ) : null}
                      <Text className="font-sans text-xs text-mocha">
                        Còn {item.availableStock} sp
                      </Text>
                    </View>

                    <View className="flex-row items-center justify-between">
                      <Text className="font-display text-base text-charcoal">
                        {formatVnd(item.unitPrice)}
                      </Text>
                      <QuantityStepper
                        value={item.quantity}
                        min={1}
                        max={Math.min(20, Math.max(1, item.availableStock))}
                        onChange={(qty) => void handleUpdateQty(item, qty)}
                      />
                    </View>
                  </View>
                </View>
              ))}

              <DashedDivider verticalMargin={6} />

              <View
                style={{
                  backgroundColor: "#FFFFFF",
                  borderRadius: 24,
                  borderWidth: 1,
                  borderColor: colors.border,
                  padding: 16,
                  gap: 10,
                }}
              >
                <View className="flex-row justify-between">
                  <Text className="font-sans text-sm text-mocha">Tạm tính</Text>
                  <Text className="font-sans text-sm text-charcoal">{formatVnd(subtotal)}</Text>
                </View>
                {bundleDiscount > 0 ? (
                  <View className="flex-row justify-between">
                    <Text className="font-sans text-sm text-mocha">Ưu đãi combo</Text>
                    <Text className="font-sans text-sm text-success">
                      -{formatVnd(bundleDiscount)}
                    </Text>
                  </View>
                ) : null}
                <View className="flex-row justify-between">
                  <Text className="font-sans text-sm text-mocha">Phí vận chuyển ước tính</Text>
                  <Text className="font-sans text-sm text-success">
                    {shippingFee === 0 ? "0 ₫ (Miễn phí)" : formatVnd(shippingFee)}
                  </Text>
                </View>
                <DashedDivider verticalMargin={4} />
                <View className="flex-row items-center justify-between">
                  <Text className="font-display text-lg text-charcoal">Tổng cộng</Text>
                  <Text className="font-display text-xl text-charcoal">
                    {formatVnd(totalAmount)}
                  </Text>
                </View>
                <View className="mt-2" style={{ gap: 8 }}>
                  <Button
                    label="Tiến hành thanh toán"
                    fullWidth
                    onPress={() =>
                      router.push(profile ? "/checkout" : "/guest-checkout")
                    }
                  />
                </View>
              </View>
            </View>
          )}
        </View>

        {recommended.length > 0 ? (
          <View
            style={{
              marginTop: 8,
              borderTopLeftRadius: 30,
              borderTopRightRadius: 30,
              borderTopWidth: 1,
              borderColor: colors.border,
              backgroundColor: colors.cream,
              padding: 16,
              gap: 12,
            }}
          >
            <Text className="font-display text-lg text-charcoal">Có thể bạn sẽ thích</Text>
            <View className="flex-row gap-3">
              {recommended.map((item) => (
                <ProductCard
                  key={item.id}
                  name={item.name}
                  price={item.basePrice}
                  imageSource={resolveProductImageSource(
                    item.slug,
                    item.primaryImageUrl,
                  )}
                  artworkTone={resolveProductTone(item.slug)}
                  editionTag={formatEditDisplay(item.editionCode, item.editLabel)}
                  onPress={() =>
                    router.push({ pathname: "/product/[slug]", params: { slug: item.slug } })
                  }
                  onQuickAdd={() =>
                    router.push({ pathname: "/product/[slug]", params: { slug: item.slug } })
                  }
                />
              ))}
            </View>
          </View>
        ) : null}
      </ScrollView>
    </SafeAreaView>
  );
}
