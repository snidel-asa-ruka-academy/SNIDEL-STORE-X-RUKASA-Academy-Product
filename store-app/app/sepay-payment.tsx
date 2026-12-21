import React, { useCallback, useEffect, useState } from "react";
import { Pressable, ScrollView, Text, View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { useRouter } from "expo-router";
import * as Clipboard from "expo-clipboard";
import { Clock, Copy, QrCode } from "lucide-react-native";
import { Badge, Button, StateView, TopBar } from "@/components/ui";
import { useAuthStore } from "@/features/auth";
import {
  getPaymentStatusMeta,
  orderApi,
  submitSepayCheckoutForm,
  useCheckoutSessionStore,
  useRetryPaymentMutation,
} from "@/features/orders";
import { formatVnd } from "@/lib/format";
import { isApiError } from "@/types/problemDetail";
import { colors } from "@/theme";

function formatRemainingTime(expiresAtIso?: string | null): string {
  if (!expiresAtIso) return "30:00";
  const diffMs = new Date(expiresAtIso).getTime() - Date.now();
  if (!Number.isFinite(diffMs) || diffMs <= 0) return "00:00 (Hết hạn)";
  const totalSec = Math.floor(diffMs / 1000);
  const mins = Math.floor(totalSec / 60);
  const secs = totalSec % 60;
  return `${String(mins).padStart(2, "0")}:${String(secs).padStart(2, "0")}`;
}

export default function SepayPaymentScreen() {
  const router = useRouter();
  const profile = useAuthStore((s) => s.profile);
  const {
    lastPlacedOrder,
    paymentSession,
    guestContact,
    setPlacedOrderSession,
    updateLastPlacedOrder,
  } = useCheckoutSessionStore();
  const retryMutation = useRetryPaymentMutation();

  const [copied, setCopied] = useState(false);
  const [checking, setChecking] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [countdown, setCountdown] = useState(() =>
    formatRemainingTime(lastPlacedOrder?.paymentExpiresAt),
  );

  useEffect(() => {
    setCountdown(formatRemainingTime(lastPlacedOrder?.paymentExpiresAt));
    const timer = setInterval(() => {
      setCountdown(formatRemainingTime(lastPlacedOrder?.paymentExpiresAt));
    }, 1000);
    return () => clearInterval(timer);
  }, [lastPlacedOrder?.paymentExpiresAt]);

  const checkPaymentStatus = useCallback(
    async (silent = false) => {
      if (!lastPlacedOrder) return;
      if (!silent) {
        setChecking(true);
        setErrorMessage(null);
      }

      try {
        if (profile) {
          const statusRes = await orderApi.getPaymentStatus(lastPlacedOrder.orderCode);
          if (statusRes.paymentStatus === "PAID") {
            updateLastPlacedOrder({ ...lastPlacedOrder, paymentStatus: "PAID" });
            router.replace("/order-success");
          } else if (!silent) {
            updateLastPlacedOrder({
              ...lastPlacedOrder,
              paymentStatus: statusRes.paymentStatus,
            });
          }
        } else if (guestContact) {
          const guestOrder = await orderApi.lookupGuestOrder({
            orderCode: lastPlacedOrder.orderCode,
            contact: guestContact,
          });
          updateLastPlacedOrder(guestOrder);
          if (guestOrder.paymentStatus === "PAID") {
            router.replace("/order-success");
          }
        }
      } catch (error) {
        if (!silent) {
          setErrorMessage(
            isApiError(error)
              ? error.detail
              : "Không kiểm tra được trạng thái thanh toán.",
          );
        }
      } finally {
        if (!silent) setChecking(false);
      }
    },
    [guestContact, lastPlacedOrder, profile, router, updateLastPlacedOrder],
  );

  useEffect(() => {
    if (!lastPlacedOrder || lastPlacedOrder.paymentStatus === "PAID") {
      return;
    }
    const poll = setInterval(() => {
      void checkPaymentStatus(true);
    }, 5000);
    return () => clearInterval(poll);
  }, [checkPaymentStatus, lastPlacedOrder]);

  const handleOpenGateway = async () => {
    if (!paymentSession) return;
    setErrorMessage(null);
    try {
      await submitSepayCheckoutForm(paymentSession);
    } catch (error) {
      setErrorMessage(
        error instanceof Error ? error.message : "Không thể mở cổng SePay.",
      );
    }
  };

  const handleCopyCode = async () => {
    if (!lastPlacedOrder) return;
    setCopied(false);
    setErrorMessage(null);
    try {
      await Clipboard.setStringAsync(lastPlacedOrder.orderCode);
      setCopied(true);
    } catch {
      setErrorMessage("Không thể sao chép mã đơn hàng. Vui lòng thử lại.");
    }
  };

  const handleRetryPayment = async () => {
    if (!lastPlacedOrder || !profile) return;
    setErrorMessage(null);
    try {
      const res = await retryMutation.mutateAsync(lastPlacedOrder.orderCode);
      setPlacedOrderSession({ order: res.order, payment: res.payment });
      setCopied(false);
    } catch (error) {
      setErrorMessage(
        isApiError(error) ? error.detail : "Không thể tạo lại phiên thanh toán.",
      );
    }
  };

  if (!lastPlacedOrder) {
    return (
      <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
        <TopBar title="Thanh toán SePay" leftMode="back" />
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView
            kind="empty"
            title="Không có phiên thanh toán đang mở"
            message="Hãy chọn đơn hàng cần thanh toán từ danh sách đơn hàng."
            actionLabel="Xem đơn hàng"
            onAction={() => router.replace("/(tabs)/orders")}
          />
        </View>
      </SafeAreaView>
    );
  }

  const paymentMeta = getPaymentStatusMeta(lastPlacedOrder.paymentStatus);

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
      <TopBar title="Thanh toán SePay" leftMode="back" />

      <ScrollView
        showsVerticalScrollIndicator={false}
        contentContainerStyle={{ padding: 16, paddingBottom: 32, gap: 16, alignItems: "center" }}
      >
        <Text className="font-display text-base text-charcoal">
          Mã đơn hàng: {lastPlacedOrder.orderCode}
        </Text>

        <View
          style={{
            flexDirection: "row",
            alignItems: "center",
            gap: 8,
            paddingHorizontal: 16,
            paddingVertical: 8,
            borderRadius: 9999,
            backgroundColor: colors.blush,
          }}
        >
          <Clock size={15} color={colors.charcoal} strokeWidth={1.8} />
          <Text className="font-sans text-xs text-charcoal">
            Phiên thanh toán còn {countdown}
          </Text>
        </View>

        <View
          style={{
            width: "100%",
            backgroundColor: "#FFFFFF",
            borderRadius: 28,
            borderWidth: 1,
            borderColor: colors.border,
            padding: 20,
            alignItems: "center",
            gap: 14,
          }}
        >
          <View
            style={{
              width: 196,
              height: 196,
              borderRadius: 20,
              backgroundColor: colors.ivory,
              borderWidth: 1,
              borderColor: colors.border,
              alignItems: "center",
              justifyContent: "center",
            }}
          >
            <QrCode size={132} color={colors.charcoal} strokeWidth={1.25} />
          </View>

          <View className="items-center">
            <Text className="font-sans text-xs text-mocha">Số tiền cần chuyển</Text>
            <Text className="font-display text-3xl text-charcoal">
              {formatVnd(lastPlacedOrder.totalAmount)}
            </Text>
          </View>

          <Pressable
            accessibilityRole="button"
            accessibilityLabel={`Sao chép mã đơn ${lastPlacedOrder.orderCode}`}
            onPress={() => void handleCopyCode()}
            style={{
              minHeight: 44,
              paddingHorizontal: 14,
              borderRadius: 9999,
              backgroundColor: colors.cream,
              borderWidth: 1,
              borderColor: colors.border,
              flexDirection: "row",
              alignItems: "center",
              gap: 8,
            }}
          >
            <Text className="font-sans text-xs text-charcoal">
              Nội dung: {lastPlacedOrder.orderCode}
            </Text>
            <Copy size={14} color={colors.mocha} />
            {copied ? (
              <Text className="font-sans text-[11px] text-success">Đã chép</Text>
            ) : null}
          </Pressable>

          <Badge label={paymentMeta.label} tone={paymentMeta.tone} />
        </View>

        {errorMessage ? (
          <View
            style={{
              width: "100%",
              borderRadius: 16,
              backgroundColor: "#FDF2F3",
              borderWidth: 1,
              borderColor: colors.error,
              padding: 12,
            }}
          >
            <Text className="font-sans text-xs text-danger">{errorMessage}</Text>
          </View>
        ) : null}

        <View style={{ width: "100%", gap: 10 }}>
          {paymentSession?.checkoutUrl ? (
            <Button
              label="Mở cổng thanh toán SePay"
              fullWidth
              onPress={() => void handleOpenGateway()}
            />
          ) : null}
          <Button
            label="Kiểm tra trạng thái thanh toán"
            variant="secondary"
            fullWidth
            loading={checking}
            onPress={() => void checkPaymentStatus(false)}
          />
          {profile ? (
            <Button
              label="Tạo lại phiên (Thanh toán lại)"
              variant="ghost"
              fullWidth
              loading={retryMutation.isPending}
              onPress={() => void handleRetryPayment()}
            />
          ) : null}
        </View>
      </ScrollView>
    </SafeAreaView>
  );
}
