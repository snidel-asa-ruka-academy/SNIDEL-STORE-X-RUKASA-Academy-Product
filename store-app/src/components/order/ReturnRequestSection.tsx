import React, { useState } from "react";
import { Image, Pressable, Text, View } from "react-native";
import { Badge, Button, Chip, LabeledInput } from "@/components/ui";
import {
  getReturnStatusLabel,
  getReturnTypeLabel,
  useCreateReturnMutation,
  useOrderReturnsQuery,
  type ReturnRequestResponse,
  type ReturnRequestStatus,
  type ReturnRequestType,
} from "@/features/aftersales";
import { formatDateTimeVN } from "@/lib/format";
import { isApiError } from "@/types/problemDetail";
import { colors } from "@/theme";
import type { Order, OrderItem } from "@/types/api";

const RETURN_TYPES: ReturnRequestType[] = [
  "EXCHANGE_SIZE",
  "RETURN_REFUND",
  "DEFECT_REPORT",
];
const SIZES = ["XS", "S", "M", "L"];
const MIN_REASON = 10;
const MAX_REASON = 1000;
const MAX_EVIDENCE_URL = 500;

// store-web rule: only CANCELLED / REJECTED orders cannot request a return.
function isReturnEligible(status: Order["status"]): boolean {
  return status !== "CANCELLED" && status !== "REJECTED";
}

function statusBadgeTone(status: ReturnRequestStatus) {
  switch (status) {
    case "PENDING":
      return "blush" as const;
    case "APPROVED":
      return "lavender" as const;
    case "REJECTED":
      return "cream" as const;
    case "COMPLETED":
      return "mint" as const;
  }
}

function isHttpsUrl(value: string): boolean {
  if (!value) return false;
  try {
    const url = new URL(value);
    return url.protocol === "https:" && Boolean(url.hostname);
  } catch {
    return false;
  }
}

function ReturnRequestCard({ request }: { request: ReturnRequestResponse }) {
  const [brokenPreview, setBrokenPreview] = useState(false);
  const evidenceUrl =
    request.evidenceImageUrl && isHttpsUrl(request.evidenceImageUrl)
      ? request.evidenceImageUrl
      : null;

  return (
    <View
      style={{
        backgroundColor: colors.ivory,
        borderRadius: 16,
        borderWidth: 1,
        borderColor: colors.border,
        padding: 12,
        gap: 6,
      }}
    >
      <View className="flex-row items-center justify-between">
        <Text className="font-sans text-sm text-charcoal" numberOfLines={1}>
          {request.productName}
          {request.currentSize ? ` · Size ${request.currentSize}` : ""}
        </Text>
        <Badge
          label={getReturnStatusLabel(request.status)}
          tone={statusBadgeTone(request.status)}
        />
      </View>
      <Text className="font-sans text-xs text-mocha">
        {getReturnTypeLabel(request.requestedType)}
        {request.requestedSize ? ` → size ${request.requestedSize}` : ""} ·{" "}
        {formatDateTimeVN(request.createdAt)}
      </Text>
      {request.requestedSizeInStock === false ? (
        <Text className="font-sans text-xs text-warning">
          ⚠ Size {request.requestedSize} hiện đã hết hàng, shop sẽ liên hệ tư vấn
          phương án khác.
        </Text>
      ) : null}
      <Text className="font-sans text-xs leading-5 text-charcoal">
        Lý do: {request.reason}
      </Text>
      {request.adminNote ? (
        <Text className="font-sans text-xs leading-5 text-mocha">
          Phản hồi shop: {request.adminNote}
        </Text>
      ) : null}
      {evidenceUrl && !brokenPreview ? (
        <Image
          source={{ uri: evidenceUrl }}
          accessibilityLabel="Ảnh minh chứng"
          onError={() => setBrokenPreview(true)}
          style={{
            width: "100%",
            height: 140,
            borderRadius: 12,
            backgroundColor: colors.cream,
          }}
          resizeMode="cover"
        />
      ) : null}
    </View>
  );
}

export interface ReturnRequestSectionProps {
  order: Order;
}

export function ReturnRequestSection({ order }: ReturnRequestSectionProps) {
  const returnsQuery = useOrderReturnsQuery(order.orderCode, true);
  const createMutation = useCreateReturnMutation(order.orderCode);

  const [open, setOpen] = useState(false);
  const [orderItemId, setOrderItemId] = useState<number>(order.items[0]?.id ?? 0);
  const [type, setType] = useState<ReturnRequestType>("EXCHANGE_SIZE");
  const [requestedSize, setRequestedSize] = useState("");
  const [reason, setReason] = useState("");
  const [contactEmail, setContactEmail] = useState("");
  const [contactPhone, setContactPhone] = useState("");
  const [evidenceImageUrl, setEvidenceImageUrl] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [success, setSuccess] = useState(false);

  const eligible = isReturnEligible(order.status);
  const selectedItem = order.items.find((item) => item.id === orderItemId);
  const needsSize = type === "EXCHANGE_SIZE";
  const trimmedEvidenceUrl = evidenceImageUrl.trim();

  function validate(): Record<string, string> {
    const next: Record<string, string> = {};
    if (!selectedItem) next.orderItemId = "Vui lòng chọn sản phẩm cần đổi / trả.";
    if (needsSize) {
      if (!requestedSize) next.requestedSize = "Vui lòng chọn size muốn đổi.";
      else if (selectedItem && requestedSize === selectedItem.size) {
        next.requestedSize = "Size muốn đổi phải khác size hiện tại của sản phẩm.";
      }
    }
    const trimmedReason = reason.trim();
    if (!trimmedReason) next.reason = "Vui lòng nhập lý do.";
    else if (trimmedReason.length < MIN_REASON) {
      next.reason = `Lý do cần ít nhất ${MIN_REASON} ký tự để shop xử lý nhanh hơn.`;
    } else if (trimmedReason.length > MAX_REASON) {
      next.reason = `Lý do tối đa ${MAX_REASON} ký tự.`;
    }
    const trimmedContactEmail = contactEmail.trim();
    if (trimmedContactEmail && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedContactEmail)) {
      next.contactEmail = "Email không hợp lệ.";
    }
    if (trimmedEvidenceUrl) {
      if (trimmedEvidenceUrl.length > MAX_EVIDENCE_URL) {
        next.evidenceImageUrl = `Link ảnh tối đa ${MAX_EVIDENCE_URL} ký tự.`;
      } else if (!isHttpsUrl(trimmedEvidenceUrl)) {
        next.evidenceImageUrl = "Link ảnh cần bắt đầu bằng https:// để đảm bảo an toàn.";
      }
    }
    return next;
  }

  const handleSelectItem = (item: OrderItem) => {
    setOrderItemId(item.id);
    setErrors((prev) => ({ ...prev, orderItemId: "" }));
    setSuccess(false);
  };

  const handleSubmit = async () => {
    setSubmitError(null);
    setSuccess(false);
    const nextErrors = validate();
    setErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0 || !selectedItem) return;

    try {
      await createMutation.mutateAsync({
        orderCode: order.orderCode,
        orderItemId: selectedItem.id,
        productName: selectedItem.productName,
        currentSize: selectedItem.size,
        requestedType: type,
        requestedSize: needsSize ? requestedSize : null,
        reason: reason.trim(),
        ...(contactEmail.trim() ? { contactEmail: contactEmail.trim() } : {}),
        ...(contactPhone.trim() ? { contactPhone: contactPhone.trim() } : {}),
        ...(trimmedEvidenceUrl ? { evidenceImageUrl: trimmedEvidenceUrl } : {}),
      });
      setSuccess(true);
      setOpen(false);
      setRequestedSize("");
      setReason("");
      setEvidenceImageUrl("");
    } catch (error) {
      setSubmitError(
        isApiError(error)
          ? error.detail
          : "Không gửi được yêu cầu lúc này. Vui lòng thử lại sau ít phút.",
      );
    }
  };

  const returns = returnsQuery.data ?? [];

  return (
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
      <Pressable
        accessibilityRole="button"
        accessibilityLabel="Yêu cầu đổi trả / Hoàn tiền"
        onPress={() => setOpen(!open)}
        style={{ minHeight: 36, flexDirection: "row", alignItems: "center" }}
      >
        <Text className="font-display text-base text-charcoal">
          {open ? "▼ Ẩn form" : "Yêu cầu đổi trả / Hoàn tiền"}
        </Text>
      </Pressable>

      {!eligible ? (
        <Text className="font-sans text-xs text-mocha">
          Đơn hàng đã bị hủy / từ chối nên không thể gửi yêu cầu đổi trả.
        </Text>
      ) : null}

      {returnsQuery.isLoading ? (
        <Text className="font-sans text-xs text-mocha">Đang tải yêu cầu đổi trả...</Text>
      ) : returnsQuery.isError ? (
        <Text className="font-sans text-xs text-danger">
          Không tải được danh sách yêu cầu đổi trả. Vui lòng thử lại sau.
        </Text>
      ) : returns.length === 0 ? (
        <Text className="font-sans text-xs text-mocha">
          Chưa có yêu cầu đổi trả nào cho đơn hàng này.
        </Text>
      ) : (
        <View style={{ gap: 10 }}>
          {returns.map((request) => (
            <ReturnRequestCard key={request.id} request={request} />
          ))}
        </View>
      )}

      {eligible && open ? (
        <View
          style={{
            marginTop: 4,
            backgroundColor: colors.cream,
            borderRadius: 16,
            borderWidth: 1,
            borderColor: colors.border,
            padding: 12,
            gap: 10,
          }}
        >
          <Text className="font-sans text-xs text-mocha">Sản phẩm</Text>
          <View className="flex-row flex-wrap" style={{ gap: 8 }}>
            {order.items.map((item) => (
              <Chip
                key={item.id}
                label={`${item.productName} / Size ${item.size}`}
                active={orderItemId === item.id}
                onPress={() => handleSelectItem(item)}
              />
            ))}
          </View>
          {errors.orderItemId ? (
            <Text className="font-sans text-xs text-danger">{errors.orderItemId}</Text>
          ) : null}

          <Text className="font-sans text-xs text-mocha">Loại yêu cầu</Text>
          <View className="flex-row flex-wrap" style={{ gap: 8 }}>
            {RETURN_TYPES.map((t) => (
              <Chip
                key={t}
                label={getReturnTypeLabel(t)}
                active={type === t}
                onPress={() => {
                  setType(t);
                  setSuccess(false);
                }}
              />
            ))}
          </View>

          {needsSize ? (
            <View style={{ gap: 6 }}>
              <Text className="font-sans text-xs text-mocha">Size muốn đổi</Text>
              <View className="flex-row flex-wrap" style={{ gap: 8 }}>
                {SIZES.map((size) => (
                  <Chip
                    key={size}
                    label={size}
                    active={requestedSize === size}
                    onPress={() => {
                      setRequestedSize(size);
                      setErrors((prev) => ({ ...prev, requestedSize: "" }));
                      setSuccess(false);
                    }}
                  />
                ))}
              </View>
              {errors.requestedSize ? (
                <Text className="font-sans text-xs text-danger">{errors.requestedSize}</Text>
              ) : null}
            </View>
          ) : null}

          <LabeledInput
            label="Lý do"
            value={reason}
            onChangeText={(text) => {
              setReason(text);
              setSuccess(false);
            }}
            multiline
            placeholder="Mô tả chi tiết vấn đề để shop xử lý nhanh hơn..."
          />
          {errors.reason ? (
            <Text className="font-sans text-xs text-danger">{errors.reason}</Text>
          ) : null}

          <LabeledInput
            label="Email liên hệ (tùy chọn)"
            value={contactEmail}
            onChangeText={(text) => {
              setContactEmail(text);
              setSuccess(false);
            }}
            keyboardType="email-address"
            autoCapitalize="none"
            placeholder="ban@email.com"
          />
          {errors.contactEmail ? (
            <Text className="font-sans text-xs text-danger">{errors.contactEmail}</Text>
          ) : null}

          <LabeledInput
            label="Số điện thoại liên hệ (tùy chọn)"
            value={contactPhone}
            onChangeText={(text) => {
              setContactPhone(text);
              setSuccess(false);
            }}
            keyboardType="phone-pad"
            placeholder="0901234567"
          />

          <LabeledInput
            label="Link ảnh minh chứng (https://, tùy chọn)"
            value={evidenceImageUrl}
            onChangeText={(text) => {
              setEvidenceImageUrl(text);
              setSuccess(false);
            }}
            autoCapitalize="none"
            placeholder="https://..."
          />
          {errors.evidenceImageUrl ? (
            <Text className="font-sans text-xs text-danger">{errors.evidenceImageUrl}</Text>
          ) : null}

          {submitError ? (
            <Text className="font-sans text-xs text-danger">{submitError}</Text>
          ) : null}
          {success ? (
            <Text className="font-sans text-xs text-success">
              ✓ Đã gửi yêu cầu đổi trả, shop sẽ phản hồi trong 24-48h!
            </Text>
          ) : null}

          <Button
            label={createMutation.isPending ? "Đang gửi..." : "Gửi yêu cầu"}
            fullWidth
            loading={createMutation.isPending}
            onPress={() => void handleSubmit()}
          />
        </View>
      ) : null}
    </View>
  );
}
