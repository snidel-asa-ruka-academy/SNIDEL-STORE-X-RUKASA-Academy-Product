import React, { useState } from "react";
import { Pressable, ScrollView, Text, View } from "react-native";
import { Image } from "expo-image";
import { SafeAreaView } from "react-native-safe-area-context";
import { useRouter } from "expo-router";
import { ChevronDown, ChevronRight, ChevronUp, Plus, Trash2 } from "lucide-react-native";
import { Badge, Button, LabeledInput, StateView, TopBar } from "@/components/ui";
import { useAuthStore } from "@/features/auth";
import {
  useAddClosetItemMutation,
  useClosetOverviewQuery,
  useDeleteClosetItemMutation,
  type ClosetItem,
} from "@/features/closet";
import { formatDateVN } from "@/lib/format";
import { isApiError } from "@/types/problemDetail";
import { colors } from "@/theme";

export default function ClosetScreen() {
  const router = useRouter();
  const profile = useAuthStore((s) => s.profile);
  const overviewQuery = useClosetOverviewQuery(Boolean(profile));
  const addMutation = useAddClosetItemMutation();
  const deleteMutation = useDeleteClosetItemMutation();

  const [formOpen, setFormOpen] = useState(false);
  const [name, setName] = useState("");
  const [category, setCategory] = useState("");
  const [colorName, setColorName] = useState("");
  const [notes, setNotes] = useState("");
  const [formError, setFormError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [confirmDeleteId, setConfirmDeleteId] = useState<number | null>(null);

  const purchased = overviewQuery.data?.purchasedItems ?? [];
  const custom = overviewQuery.data?.customItems ?? [];

  const resetForm = () => {
    setName("");
    setCategory("");
    setColorName("");
    setNotes("");
    setFormError(null);
    setFieldErrors({});
  };

  const handleAdd = async () => {
    setFormError(null);
    setFieldErrors({});
    const clientErrors: Record<string, string> = {};
    if (!name.trim()) clientErrors.name = "Vui lòng nhập tên món đồ.";
    if (!category.trim()) clientErrors.category = "Vui lòng nhập danh mục.";
    if (Object.keys(clientErrors).length > 0) {
      setFieldErrors(clientErrors);
      return;
    }

    try {
      await addMutation.mutateAsync({
        name: name.trim(),
        category: category.trim(),
        colorName: colorName.trim() || null,
        notes: notes.trim() || null,
      });
      resetForm();
      setFormOpen(false);
    } catch (error) {
      if (isApiError(error)) {
        setFormError(error.detail);
        const next: Record<string, string> = {};
        if (error.field) next[error.field] = error.detail;
        if (error.errors) Object.assign(next, error.errors);
        setFieldErrors(next);
      } else {
        setFormError("Không thể thêm món đồ. Vui lòng thử lại.");
      }
    }
  };

  const handleDelete = async (item: ClosetItem) => {
    setFormError(null);
    try {
      await deleteMutation.mutateAsync(item.id);
      setConfirmDeleteId(null);
    } catch (error) {
      setFormError(
        isApiError(error) ? error.detail : "Không thể xóa món đồ. Vui lòng thử lại.",
      );
    }
  };

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
      <TopBar title="Tủ đồ số" leftMode="back" />

      {!profile ? (
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView
            kind="empty"
            title="Đăng nhập để mở tủ đồ số"
            message="Lưu lại những món bạn đã mua và tự thêm món đồ yêu thích để phối đồ dễ dàng hơn."
            actionLabel="Đăng nhập / Đăng ký"
            onAction={() => router.push("/auth")}
          />
        </View>
      ) : overviewQuery.isLoading ? (
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView kind="loading" title="Đang tải tủ đồ số..." />
        </View>
      ) : overviewQuery.isError ? (
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView
            kind="error"
            title="Không tải được tủ đồ số"
            message={
              isApiError(overviewQuery.error)
                ? overviewQuery.error.detail
                : "Vui lòng kiểm tra kết nối và thử lại."
            }
            actionLabel="Thử lại"
            onAction={() => void overviewQuery.refetch()}
          />
        </View>
      ) : (
        <ScrollView
          showsVerticalScrollIndicator={false}
          contentContainerStyle={{ padding: 16, paddingBottom: 32, gap: 18 }}
        >
          <View style={{ gap: 10 }}>
            <View className="flex-row items-center justify-between">
              <Text className="font-display text-lg text-charcoal">
                Món đã mua (Đơn hoàn tất)
              </Text>
              <Badge label={`${purchased.length}`} tone="cream" />
            </View>

            {purchased.length === 0 ? (
              <View
                style={{
                  backgroundColor: colors.surface,
                  borderRadius: 20,
                  borderWidth: 1,
                  borderColor: colors.border,
                  padding: 16,
                }}
              >
                <Text className="font-sans text-xs leading-5 text-mocha">
                  Chưa có món đồ nào từ đơn hàng hoàn tất. Khi đơn hàng của bạn giao thành
                  công, sản phẩm sẽ tự động xuất hiện tại đây.
                </Text>
              </View>
            ) : (
              purchased.map((item) => (
                <Pressable
                  key={`${item.productId}-${item.orderCode}`}
                  accessibilityRole="button"
                  accessibilityLabel={`Xem sản phẩm ${item.productName}`}
                  onPress={() =>
                    router.push({
                      pathname: "/product/[slug]",
                      params: { slug: item.productSlug },
                    })
                  }
                  style={{
                    flexDirection: "row",
                    alignItems: "center",
                    gap: 12,
                    backgroundColor: "#FFFFFF",
                    borderRadius: 20,
                    borderWidth: 1,
                    borderColor: colors.border,
                    padding: 12,
                  }}
                >
                  <View
                    style={{
                      width: 64,
                      height: 64,
                      borderRadius: 14,
                      backgroundColor: colors.cream,
                      overflow: "hidden",
                    }}
                  >
                    {item.imageUrl ? (
                      <Image
                        source={{ uri: item.imageUrl }}
                        style={{ width: "100%", height: "100%" }}
                        contentFit="cover"
                        accessibilityLabel={item.productName}
                      />
                    ) : null}
                  </View>
                  <View style={{ flex: 1, gap: 2 }}>
                    <Text className="font-sans text-sm text-charcoal" numberOfLines={2}>
                      {item.productName}
                    </Text>
                    <Text className="font-sans text-xs text-mocha">
                      {[item.color, item.size].filter(Boolean).join(" · ") || "—"}
                    </Text>
                    <Text className="font-sans text-xs text-mocha" numberOfLines={1}>
                      Đơn {item.orderCode} · {formatDateVN(item.purchasedAt)}
                    </Text>
                  </View>
                  <ChevronRight size={18} color={colors.mocha} strokeWidth={1.8} />
                </Pressable>
              ))
            )}
          </View>

          <View style={{ gap: 10 }}>
            <View className="flex-row items-center justify-between">
              <Text className="font-display text-lg text-charcoal">Tủ đồ tự thêm</Text>
              <Badge label={`${custom.length}`} tone="blush" />
            </View>

            {formError ? (
              <View
                style={{
                  borderRadius: 12,
                  backgroundColor: "#FDF2F3",
                  borderWidth: 1,
                  borderColor: colors.error,
                  padding: 10,
                }}
              >
                <Text className="font-sans text-xs text-danger">{formError}</Text>
              </View>
            ) : null}

            {custom.length === 0 ? (
              <View
                style={{
                  backgroundColor: colors.surface,
                  borderRadius: 20,
                  borderWidth: 1,
                  borderColor: colors.border,
                  padding: 16,
                }}
              >
                <Text className="font-sans text-xs leading-5 text-mocha">
                  Bạn chưa tự thêm món đồ nào. Thêm áo, váy, túi hay giày bạn đang có để gợi
                  ý phối đồ cùng sản phẩm của SNIDEL.
                </Text>
              </View>
            ) : (
              custom.map((item) => (
                <View
                  key={item.id}
                  style={{
                    backgroundColor: "#FFFFFF",
                    borderRadius: 20,
                    borderWidth: 1,
                    borderColor: colors.border,
                    padding: 14,
                    gap: 6,
                  }}
                >
                  <View className="flex-row items-center justify-between gap-2">
                    <Text className="flex-1 font-sans text-sm text-charcoal">
                      {item.name}
                    </Text>
                    <Pressable
                      accessibilityRole="button"
                      accessibilityLabel={`Xóa ${item.name}`}
                      disabled={deleteMutation.isPending}
                      onPress={() => setConfirmDeleteId(item.id)}
                      style={{ minHeight: 36, justifyContent: "center", paddingLeft: 8 }}
                    >
                      <Trash2 size={16} color={colors.error} strokeWidth={1.8} />
                    </Pressable>
                  </View>
                  <View className="flex-row flex-wrap gap-2">
                    <Badge label={item.category} tone="sky" />
                    {item.colorName ? <Badge label={item.colorName} tone="cream" /> : null}
                  </View>
                  {item.notes ? (
                    <Text className="font-sans text-xs leading-5 text-mocha">
                      {item.notes}
                    </Text>
                  ) : null}

                  {confirmDeleteId === item.id ? (
                    <View
                      style={{
                        marginTop: 4,
                        paddingTop: 8,
                        borderTopWidth: 1,
                        borderTopColor: colors.border,
                        gap: 8,
                      }}
                    >
                      <Text className="font-sans text-xs text-charcoal">
                        Xóa món đồ này khỏi tủ đồ?
                      </Text>
                      <View className="flex-row gap-2">
                        <View style={{ flex: 1 }}>
                          <Button
                            label="Hủy"
                            variant="secondary"
                            fullWidth
                            onPress={() => setConfirmDeleteId(null)}
                          />
                        </View>
                        <View style={{ flex: 1 }}>
                          <Button
                            label="Xóa"
                            fullWidth
                            loading={deleteMutation.isPending}
                            onPress={() => void handleDelete(item)}
                          />
                        </View>
                      </View>
                    </View>
                  ) : null}
                </View>
              ))
            )}

            <View
              style={{
                backgroundColor: "#FFFFFF",
                borderRadius: 20,
                borderWidth: 1,
                borderColor: colors.border,
                overflow: "hidden",
              }}
            >
              <Pressable
                accessibilityRole="button"
                accessibilityLabel={formOpen ? "Thu gọn form thêm món đồ" : "Thêm món đồ mới"}
                accessibilityState={{ expanded: formOpen }}
                onPress={() => setFormOpen((open) => !open)}
                style={{
                  minHeight: 48,
                  paddingHorizontal: 14,
                  flexDirection: "row",
                  alignItems: "center",
                  justifyContent: "space-between",
                }}
              >
                <View className="flex-row items-center gap-2">
                  <Plus size={16} color={colors.textPrimary} strokeWidth={1.8} />
                  <Text className="font-sans text-sm text-charcoal">
                    Thêm món đồ mới
                  </Text>
                </View>
                {formOpen ? (
                  <ChevronUp size={18} color={colors.mocha} strokeWidth={1.8} />
                ) : (
                  <ChevronDown size={18} color={colors.mocha} strokeWidth={1.8} />
                )}
              </Pressable>

              {formOpen ? (
                <View
                  style={{
                    padding: 14,
                    paddingTop: 4,
                    gap: 10,
                    borderTopWidth: 1,
                    borderTopColor: colors.border,
                  }}
                >
                  <LabeledInput
                    label="Tên món đồ *"
                    value={name}
                    onChangeText={setName}
                    placeholder="Ví dụ: Cardigan len trắng"
                    maxLength={160}
                    error={fieldErrors.name}
                  />
                  <LabeledInput
                    label="Danh mục *"
                    value={category}
                    onChangeText={setCategory}
                    placeholder="Ví dụ: cardigan, váy, túi xách..."
                    maxLength={60}
                    error={fieldErrors.category}
                  />
                  <LabeledInput
                    label="Màu sắc"
                    value={colorName}
                    onChangeText={setColorName}
                    placeholder="Ví dụ: kem, đen, xanh pastel..."
                    maxLength={60}
                    error={fieldErrors.colorName}
                  />
                  <LabeledInput
                    label="Ghi chú"
                    value={notes}
                    onChangeText={setNotes}
                    placeholder="Chất liệu, cách phối yêu thích..."
                    maxLength={300}
                    error={fieldErrors.notes}
                  />
                  <View className="flex-row gap-2">
                    <View style={{ flex: 1 }}>
                      <Button
                        label="Hủy"
                        variant="secondary"
                        fullWidth
                        onPress={() => {
                          resetForm();
                          setFormOpen(false);
                        }}
                      />
                    </View>
                    <View style={{ flex: 1 }}>
                      <Button
                        label="Lưu vào tủ đồ"
                        fullWidth
                        loading={addMutation.isPending}
                        onPress={() => void handleAdd()}
                      />
                    </View>
                  </View>
                </View>
              ) : null}
            </View>
          </View>
        </ScrollView>
      )}
    </SafeAreaView>
  );
}
