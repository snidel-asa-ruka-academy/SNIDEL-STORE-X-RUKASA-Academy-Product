import React, { useState } from "react";
import { Pressable, ScrollView, Text, View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { useLocalSearchParams, useRouter } from "expo-router";
import { Copy } from "lucide-react-native";
import {
  Badge,
  Button,
  DashedDivider,
  GarmentArtwork,
  LabeledInput,
  StateView,
  TopBar,
} from "@/components/ui";
import { useAuthStore } from "@/features/auth";
import {
  resolveProductImageSource,
  resolveProductTone,
} from "@/features/catalog";
import {
  getOrderStatusMeta,
  getPaymentStatusMeta,
  getShipmentStatusLabel,
  useCancelOrderMutation,
  useCheckoutSessionStore,
  useOrderDetailQuery,
  useRetryPaymentMutation,
  useUpdateShippingAddressMutation,
} from "@/features/orders";
import { ReturnRequestSection } from "@/components/order/ReturnRequestSection";
import { formatDateTimeVN, formatVnd } from "@/lib/format";
import { isApiError } from "@/types/problemDetail";
import { colors } from "@/theme";

export default function OrderDetailReceiptScreen() {
  const router = useRouter();
  const { code } = useLocalSearchParams<{ code?: string }>();
  const profile = useAuthStore((s) => s.profile);
  const {
    lookedUpGuestOrder,
    lastPlacedOrder,
    setPlacedOrderSession,
  } = useCheckoutSessionStore();

  const orderQuery = useOrderDetailQuery(code, Boolean(profile));
  const cancelMutation = useCancelOrderMutation();
  const retryMutation = useRetryPaymentMutation();
  const updateShippingMutation = useUpdateShippingAddressMutation();

  const [copied, setCopied] = useState(false);
  const [cancelReason, setCancelReason] = useState("");
  const [actionError, setActionError] = useState<string | null>(null);

  // Shipping address update form
  const [showShippingForm, setShowShippingForm] = useState(false);
  const [newRecipientName, setNewRecipientName] = useState("");
  const [newRecipientPhone, setNewRecipientPhone] = useState("");
  const [newShippingAddress, setNewShippingAddress] = useState("");
  const [newNote, setNewNote] = useState("");
  const [shippingFormError, setShippingFormError] = useState<string | null>(null);
  const [shippingSuccess, setShippingSuccess] = useState(false);

  const guestFallbackOrder =
    !profile && code
      ? lookedUpGuestOrder?.orderCode === code
        ? lookedUpGuestOrder
        : lastPlacedOrder?.orderCode === code
          ? lastPlacedOrder
          : undefined
      : undefined;

  const order = profile ? orderQuery.data : guestFallbackOrder;

  if (profile && orderQuery.isLoading) {
    return (
      <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
        <TopBar title="Chi tiết đơn hàng" leftMode="back" />
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView kind="loading" title="Đang tải chi tiết đơn hàng..." />
        </View>
      </SafeAreaView>
    );
  }

  if (profile && orderQuery.isError) {
    return (
      <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
        <TopBar title="Chi tiết đơn hàng" leftMode="back" />
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView
            kind="error"
            title="Không tải được đơn hàng"
            message={
              isApiError(orderQuery.error)
                ? orderQuery.error.detail
                : "Không tìm thấy đơn hàng hoặc có lỗi kết nối."
            }
            actionLabel="Thử lại"
            onAction={() => void orderQuery.refetch()}
          />
        </View>
      </SafeAreaView>
    );
  }

  if (!order) {
    return (
      <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
        <TopBar title="Chi tiết đơn hàng" leftMode="back" />
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView
            kind="empty"
            title="Chưa có thông tin đơn hàng"
            message="Hãy tra cứu đơn hàng bằng Mã đơn và Email/SĐT đặt hàng."
            actionLabel="Tra cứu đơn Guest"
            onAction={() => router.replace("/guest-lookup")}
          />
        </View>
      </SafeAreaView>
    );
  }

  const statusMeta = getOrderStatusMeta(order.status);
  const paymentMeta = getPaymentStatusMeta(order.paymentStatus);
  const latestShipment = order.shipments?.[order.shipments.length - 1];
  const canCancel =
    Boolean(profile) && (order.status === "PENDING" || order.status === "CONFIRMED");
  const notExpired =
    !order.paymentExpiresAt ||
    new Date(order.paymentExpiresAt).getTime() > Date.now();
  const canRetrySepay =
    Boolean(profile) &&
    order.paymentMethod === "SEPAY" &&
    order.paymentStatus === "UNPAID" &&
    order.status === "PENDING" &&
    notExpired;
  const canUpdateShippingAddress =
    Boolean(profile) &&
    (order.status === "PENDING" || order.status === "CONFIRMED") &&
    !(order.shipments?.some(
      (s) => s.status === "IN_TRANSIT" || s.status === "DELIVERED",
    ) ?? false);

  const handleCopyCode = async () => {
    try {
      if (typeof navigator !== "undefined" && navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(order.orderCode);
      }
      setCopied(true);
    } catch {
      setCopied(true);
    }
  };

  const handleCancelOrder = async () => {
    setActionError(null);
    try {
      await cancelMutation.mutateAsync({
        orderCode: order.orderCode,
        body: cancelReason.trim() ? { reason: cancelReason.trim() } : {},
      });
    } catch (error) {
      setActionError(
        isApiError(error) ? error.detail : "Không thể hủy đơn hàng này.",
      );
    }
  };

  const handleRetryPayment = async () => {
    setActionError(null);
    try {
      const res = await retryMutation.mutateAsync(order.orderCode);
      setPlacedOrderSession({ order: res.order, payment: res.payment });
      router.push("/sepay-payment");
    } catch (error) {
      setActionError(
        isApiError(error)
          ? error.detail
          : "Không thể tạo lại phiên thanh toán SePay.",
      );
    }
  };

  const handleUpdateShippingAddress = async () => {
    if (!newRecipientName.trim() || newRecipientPhone.trim().length < 8 || newShippingAddress.trim().length < 5) {
      setShippingFormError("Vui lòng nhập đầy đủ thông tin hợp lệ.");
      return;
    }
    setShippingFormError(null);
    setShippingSuccess(false);
    try {
      await updateShippingMutation.mutateAsync({
        orderCode: order.orderCode,
        payload: {
          recipientName: newRecipientName.trim(),
          recipientPhone: newRecipientPhone.trim(),
          shippingAddress: newShippingAddress.trim(),
          note: newNote.trim() || undefined,
        },
      });
      setShippingSuccess(true);
      setShowShippingForm(false);
      setNewRecipientName("");
      setNewRecipientPhone("");
      setNewShippingAddress("");
      setNewNote("");
    } catch (error) {
      setShippingFormError(
        isApiError(error) ? error.detail : "Không thể cập nhật địa chỉ nhận hàng.",
      );
    }
  };

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
      <TopBar title="Chi tiết đơn hàng" leftMode="back" />

      <ScrollView
        showsVerticalScrollIndicator={false}
        contentContainerStyle={{ padding: 16, paddingBottom: 32, gap: 14 }}
      >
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
          <View className="flex-row items-center justify-between">
            <Badge label={statusMeta.label} tone={statusMeta.tone} />
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={`Sao chép mã đơn ${order.orderCode}`}
              onPress={() => void handleCopyCode()}
              style={{ minHeight: 36, flexDirection: "row", alignItems: "center", gap: 6 }}
            >
              <Text className="font-display text-sm text-charcoal">
                #{order.orderCode}
              </Text>
              <Copy size={14} color={colors.mocha} />
              {copied ? (
                <Text className="font-sans text-[11px] text-success">Đã chép</Text>
              ) : null}
            </Pressable>
          </View>

          {latestShipment ? (
            <Text className="font-sans text-xs text-mocha">
              {latestShipment.carrier} · {getShipmentStatusLabel(latestShipment.status)}
              {latestShipment.trackingCode ? ` · ${latestShipment.trackingCode}` : ""}
            </Text>
          ) : null}

          <Text className="font-sans text-sm text-charcoal">
            {order.recipientName} · {order.recipientPhone}
          </Text>
          <Text className="font-sans text-xs leading-5 text-mocha">
            {order.shippingAddress}
          </Text>
          {canUpdateShippingAddress && (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Đổi địa chỉ nhận hàng"
              onPress={() => {
                if (!showShippingForm) {
                  setNewRecipientName(order.recipientName);
                  setNewRecipientPhone(order.recipientPhone);
                  setNewShippingAddress(order.shippingAddress);
                  setNewNote(order.note ?? "");
                  setShippingFormError(null);
                  setShippingSuccess(false);
                }
                setShowShippingForm(!showShippingForm);
              }}
              style={{ marginTop: 8 }}
            >
              <Text className="font-sans text-xs text-accent underline">
                {showShippingForm ? "▼ Ẩn form" : "✎ Đổi địa chỉ nhận hàng"}
              </Text>
            </Pressable>
          )}
          {showShippingForm && (
            <View
              style={{
                marginTop: 12,
                backgroundColor: colors.cream,
                borderRadius: 16,
                borderWidth: 1,
                borderColor: colors.border,
                padding: 12,
                gap: 10,
              }}
            >
              <LabeledInput
                label="Tên người nhận"
                value={newRecipientName}
                onChangeText={setNewRecipientName}
                placeholder="Họ và tên"
              />
              <LabeledInput
                label="Số điện thoại"
                value={newRecipientPhone}
                onChangeText={setNewRecipientPhone}
                keyboardType="phone-pad"
                placeholder="0901234567"
              />
              <LabeledInput
                label="Địa chỉ nhận hàng"
                value={newShippingAddress}
                onChangeText={setNewShippingAddress}
                placeholder="Số nhà, đường, phường/xã, quận/huyện, tỉnh/TP"
              />
              <LabeledInput
                label="Ghi chú (tùy chọn)"
                value={newNote}
                onChangeText={setNewNote}
                placeholder="Giao giờ hành chính, gọi trước khi giao..."
              />
              {shippingFormError ? (
                <Text className="font-sans text-xs text-danger">{shippingFormError}</Text>
              ) : null}
              {shippingSuccess ? (
                <Text className="font-sans text-xs text-success">
                  ✓ Cập nhật địa chỉ thành công!
                </Text>
              ) : null}
              <Button
                label={updateShippingMutation.isPending ? "Đang lưu..." : "Lưu địa chỉ mới"}
                fullWidth
                loading={updateShippingMutation.isPending}
                onPress={() => void handleUpdateShippingAddress()}
              />
            </View>
          )}
          {order.note ? (
            <Text className="font-sans text-xs text-mocha">Ghi chú: {order.note}</Text>
          ) : null}
          {order.cancelReason ? (
            <Text className="font-sans text-xs text-danger">
              Lý do hủy: {order.cancelReason}
            </Text>
          ) : null}
        </View>

        {(order.statusHistory?.length ?? 0) > 0 ? (
          <View
            style={{
              backgroundColor: colors.cream,
              borderRadius: 20,
              borderWidth: 1,
              borderColor: colors.border,
              padding: 16,
              gap: 12,
            }}
          >
            <Text className="font-display text-base text-charcoal">
              Tiến trình đơn hàng
            </Text>
            {order.statusHistory?.map((step, idx) => (
              <View key={idx} className="flex-row items-start gap-3">
                <View
                  style={{
                    width: 10,
                    height: 10,
                    borderRadius: 9999,
                    marginTop: 4,
                    backgroundColor: idx === 0 ? colors.charcoal : colors.greige,
                  }}
                />
                <View style={{ flex: 1 }}>
                  <Text className="font-sans text-xs text-charcoal">
                    {getOrderStatusMeta(step.toStatus).label}
                    {step.reason ? ` — ${step.reason}` : ""}
                  </Text>
                  <Text className="font-sans text-[11px] text-mocha">
                    {formatDateTimeVN(step.createdAt)}
                  </Text>
                </View>
              </View>
            ))}
          </View>
        ) : null}

        <View
          style={{
            backgroundColor: "#FFFFFF",
            borderRadius: 20,
            borderWidth: 1,
            borderColor: colors.border,
            padding: 16,
            gap: 12,
          }}
        >
          <Text className="font-display text-base text-charcoal">
            Sản phẩm đã đặt
          </Text>
          {order.items.map((item) => (
            <View key={item.id} className="flex-row items-center gap-3">
              <View style={{ width: 56 }}>
                <GarmentArtwork
                  source={resolveProductImageSource(item.productName, item.imageUrl)}
                  tone={resolveProductTone(item.productName)}
                  aspectRatio={3 / 3.6}
                  borderRadius={12}
                  compact
                />
              </View>
              <View style={{ flex: 1 }}>
                <Text className="font-sans text-sm text-charcoal">{item.productName}</Text>
                <Text className="font-sans text-xs text-mocha">
                  {item.colorName} / Size {item.size} · ×{item.quantity}
                </Text>
              </View>
              <Text className="font-display text-sm text-charcoal">
                {formatVnd(item.lineTotal)}
              </Text>
            </View>
          ))}

          <DashedDivider verticalMargin={4} />

          <View className="flex-row justify-between">
            <Text className="font-sans text-xs text-mocha">Ngày đặt</Text>
            <Text className="font-sans text-xs text-charcoal">
              {formatDateTimeVN(order.createdAt)}
            </Text>
          </View>
          <View className="flex-row justify-between">
            <Text className="font-sans text-xs text-mocha">Thanh toán ({order.paymentMethod})</Text>
            <Text className="font-sans text-xs text-charcoal">{paymentMeta.label}</Text>
          </View>
          <View className="flex-row justify-between">
            <Text className="font-sans text-xs text-mocha">Tạm tính</Text>
            <Text className="font-sans text-xs text-charcoal">
              {formatVnd(order.subtotal)}
            </Text>
          </View>
          <View className="flex-row justify-between">
            <Text className="font-sans text-xs text-mocha">Phí vận chuyển</Text>
            <Text className="font-sans text-xs text-success">
              {order.shippingFee === 0 ? "0 ₫" : formatVnd(order.shippingFee)}
            </Text>
          </View>
          {order.discountAmount > 0 ? (
            <View className="flex-row justify-between">
              <Text className="font-sans text-xs text-mocha">Giảm giá</Text>
              <Text className="font-sans text-xs text-success">
                -{formatVnd(order.discountAmount)}
              </Text>
            </View>
          ) : null}
          <DashedDivider verticalMargin={4} />
          <View className="flex-row items-center justify-between">
            <Text className="font-display text-base text-charcoal">Tổng cộng</Text>
            <Text className="font-display text-xl text-charcoal">
              {formatVnd(order.totalAmount)}
            </Text>
          </View>
        </View>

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

        {canRetrySepay ? (
          <Button
            label="Thanh toán lại qua SePay"
            fullWidth
            loading={retryMutation.isPending}
            onPress={() => void handleRetryPayment()}
          />
        ) : null}

        <ReturnRequestSection order={order} />

        {canCancel ? (
          <View
            style={{
              backgroundColor: "#FFFFFF",
              borderRadius: 20,
              borderWidth: 1,
              borderColor: colors.border,
              padding: 16,
              gap: 10,
            }}
          >
            <LabeledInput
              label="Lý do hủy đơn (tùy chọn)"
              value={cancelReason}
              onChangeText={setCancelReason}
              placeholder="Đổi size / đổi địa chỉ giao hàng…"
            />
            <Button
              label="Hủy đơn hàng"
              variant="secondary"
              fullWidth
              loading={cancelMutation.isPending}
              onPress={() => void handleCancelOrder()}
            />
          </View>
        ) : null}
      </ScrollView>
    </SafeAreaView>
  );
}
