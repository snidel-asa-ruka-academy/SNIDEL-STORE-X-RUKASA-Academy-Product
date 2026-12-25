import React, { useState } from "react";
import { Pressable, ScrollView, StyleSheet, Text, View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { useRouter } from "expo-router";
import { QrCode, ScanLine, X } from "lucide-react-native";
import { Badge, Button, Chip, LabeledInput, StateView } from "@/components/ui";
import { PassportCard } from "@/components/order/PassportCard";
import { useProductDetailQuery } from "@/features/catalog";
import {
  getOrderStatusMeta,
  getPaymentStatusMeta,
  useCheckoutSessionStore,
  useGuestLookupMutation,
} from "@/features/orders";
import { formatVnd } from "@/lib/format";
import type { Order } from "@/types/api";
import { isApiError } from "@/types/problemDetail";
import { colors, fontFamilies, radii, spacing } from "@/theme";

const RUNWAY_SLUGS = [
  { slug: "blush-shaggy-cardigan-slip", label: "Cardigan Shaggy Slip" },
  { slug: "ribbon-bow-pinafore", label: "Ribbon Bow Pinafore" },
  { slug: "belted-wool-maxi-trench", label: "Belted Wool Trench" },
];

const ORDER_CODE_PATTERN = /^SO-\d{4}-\d+$/i;

function isNotFound(error: unknown): boolean {
  return isApiError(error) && error.status === 404;
}

function isNetworkError(error: unknown): boolean {
  return isApiError(error) && (error.status === 0 || error.code === "NETWORK_ERROR");
}

export default function QrScannerScreen() {
  const router = useRouter();
  const setLookedUpGuestOrder = useCheckoutSessionStore((s) => s.setLookedUpGuestOrder);
  const lookupMutation = useGuestLookupMutation();

  const [codeInput, setCodeInput] = useState("");
  const [contactInput, setContactInput] = useState("");
  const [activeSlug, setActiveSlug] = useState<string | null>(null);
  const [inputError, setInputError] = useState<string | null>(null);
  const [foundOrder, setFoundOrder] = useState<Order | null>(null);
  const [orderError, setOrderError] = useState<string | null>(null);

  const productQuery = useProductDetailQuery(activeSlug ?? undefined);

  const selectSlug = (slug: string) => {
    setInputError(null);
    setOrderError(null);
    setFoundOrder(null);
    setActiveSlug(slug);
  };

  const handleLookup = async () => {
    const raw = codeInput.trim();
    setInputError(null);
    setOrderError(null);
    setFoundOrder(null);
    if (!raw) {
      setInputError("Vui lòng nhập mã sản phẩm (slug) hoặc mã đơn hàng SO-2026-...");
      return;
    }

    if (ORDER_CODE_PATTERN.test(raw)) {
      setActiveSlug(null);
      const orderCode = raw.toUpperCase();
      const contact = contactInput.trim();
      if (!contact) {
        router.push("/guest-lookup");
        return;
      }
      if (contact.length < 5) {
        setInputError("Email hoặc số điện thoại cần ít nhất 5 ký tự.");
        return;
      }
      try {
        const order = await lookupMutation.mutateAsync({ orderCode, contact });
        setFoundOrder(order);
        setLookedUpGuestOrder(order, contact);
      } catch (error) {
        if (isNotFound(error)) {
          setOrderError("Không tìm thấy đơn hàng khớp với mã và thông tin liên hệ đã nhập.");
        } else if (isNetworkError(error)) {
          setOrderError("Không thể kết nối máy chủ. Vui lòng kiểm tra mạng và thử lại.");
        } else {
          setOrderError(
            isApiError(error) ? error.detail : "Không tra cứu được đơn hàng. Vui lòng thử lại.",
          );
        }
      }
      return;
    }

    setActiveSlug(raw.toLowerCase());
  };

  const handleChipPress = (slug: string) => {
    setCodeInput(slug);
    selectSlug(slug);
  };

  const product = productQuery.data;
  const showProductLoading = Boolean(activeSlug) && productQuery.isLoading;
  const showProductNotFound =
    Boolean(activeSlug) && productQuery.isError && isNotFound(productQuery.error);
  const showProductNetworkError =
    Boolean(activeSlug) && productQuery.isError && isNetworkError(productQuery.error);
  const showProductOtherError =
    Boolean(activeSlug) && productQuery.isError && !showProductNotFound && !showProductNetworkError;

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
      <View style={styles.header}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Đóng máy quét"
          onPress={() => (router.canGoBack() ? router.back() : router.replace("/"))}
          style={styles.closeBtn}
        >
          <X size={18} color={colors.charcoal} strokeWidth={2} />
        </Pressable>
        <Text style={styles.headerTitle} numberOfLines={1}>
          Hộ chiếu số sản phẩm
        </Text>
        <View style={styles.headerIcon}>
          <ScanLine size={18} color={colors.ivory} strokeWidth={1.8} />
        </View>
      </View>

      <ScrollView
        showsVerticalScrollIndicator={false}
        keyboardShouldPersistTaps="handled"
        contentContainerStyle={styles.content}
      >
        <View style={styles.hero}>
          <View style={styles.heroIconWrap}>
            <QrCode size={22} color={colors.mocha} strokeWidth={1.6} />
          </View>
          <View style={{ flex: 1, gap: 4 }}>
            <Text style={styles.heroTitle}>Digital Product Passport</Text>
            <Text style={styles.heroBody}>
              Nhập mã sản phẩm trên nhãn hoặc mã đơn hàng để tra cứu hộ chiếu số, hướng dẫn bảo quản và gợi ý phối đồ.
            </Text>
          </View>
        </View>

        <View style={styles.panel}>
          <LabeledInput
            label="Mã sản phẩm (slug) hoặc mã đơn hàng"
            value={codeInput}
            onChangeText={(value) => {
              setCodeInput(value);
              if (inputError) setInputError(null);
            }}
            autoCapitalize="none"
            autoCorrect={false}
            placeholder="blush-shaggy-cardigan-slip hoặc SO-2026-000123"
            onSubmitEditing={() => void handleLookup()}
            returnKeyType="search"
          />
          <LabeledInput
            label="Email / SĐT (chỉ cần khi tra cứu đơn khách)"
            value={contactInput}
            onChangeText={(value) => {
              setContactInput(value);
              if (inputError) setInputError(null);
            }}
            autoCapitalize="none"
            autoCorrect={false}
            placeholder="email@example.com hoặc 0901234567"
          />
          {inputError ? <Text style={styles.errorText}>{inputError}</Text> : null}
          <Button
            label="Tra cứu hộ chiếu"
            fullWidth
            loading={lookupMutation.isPending}
            onPress={() => void handleLookup()}
          />
        </View>

        <View style={{ gap: spacing.sm }}>
          <Text style={styles.chipHeading}>Mã runway thử nhanh</Text>
          <View style={styles.chipRow}>
            {RUNWAY_SLUGS.map((item) => (
              <Chip
                key={item.slug}
                label={item.label}
                active={activeSlug === item.slug}
                onPress={() => handleChipPress(item.slug)}
              />
            ))}
          </View>
        </View>

        {showProductLoading ? (
          <StateView kind="loading" title="Đang tải hộ chiếu sản phẩm…" />
        ) : null}

        {showProductNotFound ? (
          <StateView
            kind="empty"
            title="Không tìm thấy sản phẩm"
            message="Mã sản phẩm này không tồn tại hoặc đã ngừng kinh doanh. Vui lòng kiểm tra lại slug trên nhãn."
            actionLabel="Thử lại"
            onAction={() => void productQuery.refetch()}
          />
        ) : null}

        {showProductNetworkError ? (
          <StateView
            kind="error"
            title="Lỗi kết nối mạng"
            message="Không thể kết nối máy chủ. Vui lòng kiểm tra mạng và thử lại."
            actionLabel="Thử lại"
            onAction={() => void productQuery.refetch()}
          />
        ) : null}

        {showProductOtherError ? (
          <StateView
            kind="error"
            title="Không tải được hộ chiếu"
            message={
              isApiError(productQuery.error)
                ? productQuery.error.detail
                : "Đã xảy ra sự cố khi tải sản phẩm. Vui lòng thử lại."
            }
            actionLabel="Thử lại"
            onAction={() => void productQuery.refetch()}
          />
        ) : null}

        {product ? <PassportCard product={product} /> : null}

        {orderError ? (
          <StateView
            kind="error"
            title="Không tra cứu được đơn hàng"
            message={orderError}
            actionLabel="Mở trang tra cứu"
            onAction={() => router.push("/guest-lookup")}
          />
        ) : null}

        {foundOrder ? (
          <View style={styles.orderCard}>
            <View style={styles.orderHeader}>
              <Text style={styles.orderCode}>#{foundOrder.orderCode}</Text>
              <Badge
                label={getOrderStatusMeta(foundOrder.status).label}
                tone={getOrderStatusMeta(foundOrder.status).tone}
              />
            </View>
            <Text style={styles.orderMeta}>
              Thanh toán: {getPaymentStatusMeta(foundOrder.paymentStatus).label} ({foundOrder.paymentMethod})
            </Text>
            <Text style={styles.orderMeta}>
              {foundOrder.items.length} sản phẩm · Tổng {formatVnd(foundOrder.totalAmount)}
            </Text>
            <Button
              label="Xem chi tiết đơn hàng"
              variant="secondary"
              fullWidth
              onPress={() =>
                router.push({
                  pathname: "/order/[code]",
                  params: { code: foundOrder.orderCode },
                })
              }
            />
          </View>
        ) : null}
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  header: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingHorizontal: spacing.lg,
    paddingVertical: spacing.sm,
    gap: spacing.sm,
  },
  closeBtn: {
    width: 44,
    height: 44,
    borderRadius: radii.pill,
    backgroundColor: colors.charcoal,
    alignItems: "center",
    justifyContent: "center",
  },
  headerTitle: {
    flex: 1,
    textAlign: "center",
    fontFamily: fontFamilies.displayBold,
    fontSize: 15,
    color: colors.charcoal,
  },
  headerIcon: {
    width: 44,
    height: 44,
    borderRadius: radii.pill,
    backgroundColor: colors.charcoal,
    alignItems: "center",
    justifyContent: "center",
  },
  content: {
    padding: spacing.lg,
    paddingBottom: spacing.xxl,
    gap: spacing.lg,
  },
  hero: {
    flexDirection: "row",
    gap: spacing.md,
    alignItems: "flex-start",
    backgroundColor: colors.cream,
    borderRadius: radii.xl,
    borderWidth: 1,
    borderColor: colors.border,
    padding: spacing.lg,
  },
  heroIconWrap: {
    width: 44,
    height: 44,
    borderRadius: radii.pill,
    backgroundColor: colors.ivory,
    alignItems: "center",
    justifyContent: "center",
  },
  heroTitle: {
    fontFamily: fontFamilies.displayBold,
    fontSize: 18,
    color: colors.charcoal,
  },
  heroBody: {
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
    lineHeight: 18,
    color: colors.mocha,
  },
  panel: {
    backgroundColor: "#FFFFFF",
    borderRadius: radii.xl,
    borderWidth: 1,
    borderColor: colors.border,
    padding: spacing.lg,
    gap: spacing.md,
  },
  errorText: {
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
    color: colors.error,
  },
  chipHeading: {
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 12,
    letterSpacing: 0.4,
    color: colors.mocha,
  },
  chipRow: {
    flexDirection: "row",
    flexWrap: "wrap",
    gap: spacing.sm,
  },
  orderCard: {
    backgroundColor: "#FFFFFF",
    borderRadius: radii.xl,
    borderWidth: 1,
    borderColor: colors.border,
    padding: spacing.lg,
    gap: spacing.sm,
  },
  orderHeader: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    gap: spacing.sm,
  },
  orderCode: {
    fontFamily: fontFamilies.displayBold,
    fontSize: 16,
    color: colors.charcoal,
  },
  orderMeta: {
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
    color: colors.mocha,
  },
});
