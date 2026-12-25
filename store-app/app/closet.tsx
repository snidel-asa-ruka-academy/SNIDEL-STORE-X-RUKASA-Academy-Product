import React, { useState } from "react";
import { Pressable, ScrollView, Text, View } from "react-native";
import { Image } from "expo-image";
import { SafeAreaView } from "react-native-safe-area-context";
import { useRouter } from "expo-router";
import {
  CalendarDays,
  Check,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ChevronUp,
  Plus,
  Trash2,
} from "lucide-react-native";
import { Badge, Button, LabeledInput, StateView, TopBar } from "@/components/ui";
import { useAuthStore } from "@/features/auth";
import {
  useAddClosetItemMutation,
  useClosetCalendarQuery,
  useClosetOverviewQuery,
  useClosetWearStatsQuery,
  useCreateCalendarEntryMutation,
  useDeleteCalendarEntryMutation,
  useDeleteClosetItemMutation,
  useRecordClosetWearMutation,
  useToggleCalendarWornMutation,
  type ClosetItem,
  type ClosetWearStat,
  type OutfitCalendarEntry,
} from "@/features/closet";
import { formatDateVN, formatVnd } from "@/lib/format";
import { isApiError } from "@/types/problemDetail";
import { colors } from "@/theme";

function toIsoDate(date: Date): string {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

function startOfDay(date: Date): Date {
  const copy = new Date(date);
  copy.setHours(0, 0, 0, 0);
  return copy;
}

function addDays(date: Date, days: number): Date {
  const copy = new Date(date);
  copy.setDate(copy.getDate() + days);
  return copy;
}

function formatShortDate(isoDate: string): string {
  const [year, month, day] = isoDate
    .split("-")
    .map((part) => Number.parseInt(part, 10));
  if (!year || !month || !day) return isoDate;
  return `${String(day).padStart(2, "0")}/${String(month).padStart(2, "0")}`;
}

const VI_WEEKDAYS = ["CN", "T2", "T3", "T4", "T5", "T6", "T7"];

function formatCalendarDate(isoDate: string): string {
  const parsed = new Date(`${isoDate}T00:00:00`);
  if (Number.isNaN(parsed.getTime())) return isoDate;
  return `${VI_WEEKDAYS[parsed.getDay()]}, ${formatShortDate(isoDate)}`;
}

const ISO_DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;

export default function ClosetScreen() {
  const router = useRouter();
  const profile = useAuthStore((s) => s.profile);
  const overviewQuery = useClosetOverviewQuery(Boolean(profile));
  const addMutation = useAddClosetItemMutation();
  const deleteMutation = useDeleteClosetItemMutation();
  const wearStatsQuery = useClosetWearStatsQuery(Boolean(profile));
  const recordWearMutation = useRecordClosetWearMutation();

  const [calendarStart, setCalendarStart] = useState(() => startOfDay(new Date()));
  const calendarFrom = toIsoDate(calendarStart);
  const calendarTo = toIsoDate(addDays(calendarStart, 6));
  const calendarQuery = useClosetCalendarQuery(calendarFrom, calendarTo, Boolean(profile));
  const createCalendarMutation = useCreateCalendarEntryMutation();
  const toggleWornMutation = useToggleCalendarWornMutation();
  const deleteCalendarMutation = useDeleteCalendarEntryMutation();

  const [formOpen, setFormOpen] = useState(false);
  const [name, setName] = useState("");
  const [category, setCategory] = useState("");
  const [colorName, setColorName] = useState("");
  const [notes, setNotes] = useState("");
  const [formError, setFormError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [confirmDeleteId, setConfirmDeleteId] = useState<number | null>(null);

  const [calendarFormOpen, setCalendarFormOpen] = useState(false);
  const [calendarDate, setCalendarDate] = useState(() => toIsoDate(new Date()));
  const [calendarTitle, setCalendarTitle] = useState("");
  const [calendarOccasion, setCalendarOccasion] = useState("");
  const [calendarWeather, setCalendarWeather] = useState("");
  const [calendarError, setCalendarError] = useState<string | null>(null);
  const [calendarFieldError, setCalendarFieldError] = useState<string | null>(null);

  const purchased = overviewQuery.data?.purchasedItems ?? [];
  const custom = overviewQuery.data?.customItems ?? [];

  const wearStatsByKey = new Map<string, ClosetWearStat>();
  for (const stat of wearStatsQuery.data ?? []) {
    wearStatsByKey.set(`${stat.itemSource}:${stat.itemRefId}`, stat);
  }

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

  const handleRecordWear = async (item: ClosetItem) => {
    setFormError(null);
    try {
      await recordWearMutation.mutateAsync({ itemSource: "CUSTOM", itemRefId: item.id });
    } catch (error) {
      setFormError(
        isApiError(error) ? error.detail : "Không thể ghi nhận lượt mặc. Vui lòng thử lại.",
      );
    }
  };

  const handleCreateCalendarEntry = async () => {
    setCalendarError(null);
    setCalendarFieldError(null);
    const plannedDate = calendarDate.trim();
    const title = calendarTitle.trim();
    if (!ISO_DATE_PATTERN.test(plannedDate)) {
      setCalendarFieldError("Ngày cần theo định dạng YYYY-MM-DD.");
      return;
    }
    const parsedDate = new Date(`${plannedDate}T00:00:00`);
    if (Number.isNaN(parsedDate.getTime()) || toIsoDate(parsedDate) !== plannedDate) {
      setCalendarFieldError("Ngày không hợp lệ.");
      return;
    }
    if (!title) {
      setCalendarFieldError("Vui lòng nhập tên bộ đồ.");
      return;
    }
    try {
      await createCalendarMutation.mutateAsync({
        plannedDate,
        title,
        occasion: calendarOccasion.trim(),
        weatherSummary: calendarWeather.trim(),
        itemsJson: "[]",
      });
      setCalendarTitle("");
      setCalendarOccasion("");
      setCalendarWeather("");
      setCalendarFormOpen(false);
    } catch (error) {
      setCalendarError(
        isApiError(error) ? error.detail : "Không thể thêm lịch phối đồ. Vui lòng thử lại.",
      );
    }
  };

  const handleToggleWorn = async (entry: OutfitCalendarEntry) => {
    setCalendarError(null);
    try {
      await toggleWornMutation.mutateAsync({ id: entry.id, worn: !entry.worn });
    } catch (error) {
      setCalendarError(
        isApiError(error) ? error.detail : "Không thể cập nhật trạng thái. Vui lòng thử lại.",
      );
    }
  };

  const handleDeleteCalendarEntry = async (entry: OutfitCalendarEntry) => {
    setCalendarError(null);
    try {
      await deleteCalendarMutation.mutateAsync(entry.id);
    } catch (error) {
      setCalendarError(
        isApiError(error) ? error.detail : "Không thể xóa lịch phối đồ. Vui lòng thử lại.",
      );
    }
  };

  const calendarEntries = calendarQuery.data ?? [];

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
              custom.map((item) => {
                const wear = wearStatsByKey.get(`CUSTOM:${item.id}`);
                const recordingThis =
                  recordWearMutation.isPending &&
                  recordWearMutation.variables?.itemRefId === item.id;
                return (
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

                  <View className="flex-row items-center justify-between gap-2" style={{ marginTop: 2 }}>
                    <View style={{ flex: 1 }}>
                      {wearStatsQuery.isLoading ? (
                        <Text className="font-sans text-xs text-mocha">
                          Đang tải lượt mặc...
                        </Text>
                      ) : wearStatsQuery.isError ? (
                        <Text className="font-sans text-xs text-mocha">
                          Không lấy được lượt mặc.
                        </Text>
                      ) : (
                        <Text className="font-sans text-xs text-mocha">
                          {wear && wear.wearCount > 0
                            ? `Đã mặc ${wear.wearCount} lần`
                            : "Chưa mặc lần nào"}
                          {wear && wear.costPerWear > 0
                            ? ` · CPW ${formatVnd(wear.costPerWear)}`
                            : ""}
                        </Text>
                      )}
                    </View>
                    <Button
                      label="Mặc hôm nay"
                      variant="secondary"
                      loading={recordingThis}
                      onPress={() => void handleRecordWear(item)}
                    />
                  </View>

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
                );
              })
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

          <View style={{ gap: 10 }}>
            <View className="flex-row items-center justify-between">
              <View className="flex-row items-center gap-2">
                <CalendarDays size={16} color={colors.textPrimary} strokeWidth={1.8} />
                <Text className="font-display text-lg text-charcoal">
                  Lịch phối đồ 7 ngày
                </Text>
              </View>
              <Badge label={`${calendarEntries.length}`} tone="lavender" />
            </View>

            <View
              className="flex-row items-center justify-between"
              style={{
                backgroundColor: "#FFFFFF",
                borderRadius: 16,
                borderWidth: 1,
                borderColor: colors.border,
                paddingHorizontal: 8,
                paddingVertical: 4,
              }}
            >
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Xem 7 ngày trước"
                onPress={() => setCalendarStart((prev) => addDays(prev, -7))}
                style={{
                  minWidth: 44,
                  minHeight: 40,
                  alignItems: "center",
                  justifyContent: "center",
                }}
              >
                <ChevronLeft size={18} color={colors.charcoal} strokeWidth={1.8} />
              </Pressable>
              <Text className="font-sans text-xs text-charcoal">
                {formatShortDate(calendarFrom)} – {formatShortDate(calendarTo)}
              </Text>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Xem 7 ngày tiếp theo"
                onPress={() => setCalendarStart((prev) => addDays(prev, 7))}
                style={{
                  minWidth: 44,
                  minHeight: 40,
                  alignItems: "center",
                  justifyContent: "center",
                }}
              >
                <ChevronRight size={18} color={colors.charcoal} strokeWidth={1.8} />
              </Pressable>
            </View>

            {calendarError ? (
              <View
                style={{
                  borderRadius: 12,
                  backgroundColor: "#FDF2F3",
                  borderWidth: 1,
                  borderColor: colors.error,
                  padding: 10,
                }}
              >
                <Text className="font-sans text-xs text-danger">{calendarError}</Text>
              </View>
            ) : null}

            {calendarQuery.isLoading ? (
              <View
                style={{
                  backgroundColor: colors.surface,
                  borderRadius: 20,
                  borderWidth: 1,
                  borderColor: colors.border,
                  padding: 16,
                }}
              >
                <Text className="font-sans text-xs text-mocha">
                  Đang tải lịch phối đồ...
                </Text>
              </View>
            ) : calendarQuery.isError ? (
              <View
                style={{
                  backgroundColor: "#FDF2F3",
                  borderRadius: 20,
                  borderWidth: 1,
                  borderColor: colors.error,
                  padding: 16,
                  gap: 8,
                }}
              >
                <Text className="font-sans text-xs text-danger">
                  {isApiError(calendarQuery.error)
                    ? calendarQuery.error.detail
                    : "Không lấy được lịch phối đồ. Vui lòng thử lại."}
                </Text>
                <Button
                  label="Thử lại"
                  variant="secondary"
                  onPress={() => void calendarQuery.refetch()}
                  style={{ alignSelf: "flex-start" }}
                />
              </View>
            ) : calendarEntries.length === 0 ? (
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
                  Chưa có lịch phối đồ nào trong 7 ngày này. Thêm gợi ý bộ đồ để chuẩn bị
                  trước.
                </Text>
              </View>
            ) : (
              calendarEntries.map((entry) => {
                const toggling =
                  toggleWornMutation.isPending &&
                  toggleWornMutation.variables?.id === entry.id;
                const deleting =
                  deleteCalendarMutation.isPending &&
                  deleteCalendarMutation.variables === entry.id;
                return (
                  <View
                    key={entry.id}
                    style={{
                      backgroundColor: "#FFFFFF",
                      borderRadius: 20,
                      borderWidth: 1,
                      borderColor: colors.border,
                      padding: 12,
                      gap: 8,
                    }}
                  >
                    <View className="flex-row items-center justify-between gap-2">
                      <View style={{ flex: 1, gap: 2 }}>
                        <Text className="font-sans text-sm text-charcoal">
                          {entry.title || "Bộ đồ chưa đặt tên"}
                        </Text>
                        <Text className="font-sans text-xs text-mocha">
                          {formatCalendarDate(entry.plannedDate)}
                          {entry.occasion ? ` · ${entry.occasion}` : ""}
                          {entry.weatherSummary ? ` · ${entry.weatherSummary}` : ""}
                        </Text>
                      </View>
                      <Pressable
                        accessibilityRole="button"
                        accessibilityLabel={`Xóa lịch ${entry.title || entry.plannedDate}`}
                        disabled={deleting}
                        onPress={() => void handleDeleteCalendarEntry(entry)}
                        style={{
                          minWidth: 36,
                          minHeight: 36,
                          alignItems: "center",
                          justifyContent: "center",
                        }}
                      >
                        <Trash2 size={16} color={colors.error} strokeWidth={1.8} />
                      </Pressable>
                    </View>
                    <Pressable
                      accessibilityRole="button"
                      accessibilityLabel={
                        entry.worn
                          ? `Bỏ đánh dấu đã mặc ${entry.title}`
                          : `Đánh dấu đã mặc ${entry.title}`
                      }
                      accessibilityState={{ selected: entry.worn, disabled: toggling }}
                      disabled={toggling}
                      onPress={() => void handleToggleWorn(entry)}
                      style={{
                        alignSelf: "flex-start",
                        flexDirection: "row",
                        alignItems: "center",
                        gap: 6,
                        minHeight: 36,
                        paddingHorizontal: 12,
                        borderRadius: 9999,
                        borderWidth: 1,
                        borderColor: entry.worn ? colors.success : colors.border,
                        backgroundColor: entry.worn ? colors.mint : colors.ivory,
                      }}
                    >
                      <Check
                        size={14}
                        color={entry.worn ? colors.success : colors.mocha}
                        strokeWidth={2}
                      />
                      <Text
                        className="font-sans text-xs"
                        style={{ color: entry.worn ? colors.success : colors.mocha }}
                      >
                        {toggling
                          ? "Đang cập nhật..."
                          : entry.worn
                            ? "Đã mặc"
                            : "Chưa mặc"}
                      </Text>
                    </Pressable>
                  </View>
                );
              })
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
                accessibilityLabel={
                  calendarFormOpen ? "Thu gọn form thêm lịch phối đồ" : "Thêm lịch phối đồ"
                }
                accessibilityState={{ expanded: calendarFormOpen }}
                onPress={() => {
                  setCalendarFormOpen((open) => !open);
                  setCalendarFieldError(null);
                  setCalendarError(null);
                }}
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
                    Thêm lịch phối đồ
                  </Text>
                </View>
                {calendarFormOpen ? (
                  <ChevronUp size={18} color={colors.mocha} strokeWidth={1.8} />
                ) : (
                  <ChevronDown size={18} color={colors.mocha} strokeWidth={1.8} />
                )}
              </Pressable>

              {calendarFormOpen ? (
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
                    label="Ngày (YYYY-MM-DD) *"
                    value={calendarDate}
                    onChangeText={setCalendarDate}
                    placeholder="Ví dụ: 2026-12-25"
                    maxLength={10}
                    error={calendarFieldError ?? undefined}
                  />
                  <LabeledInput
                    label="Tên bộ đồ *"
                    value={calendarTitle}
                    onChangeText={setCalendarTitle}
                    placeholder="Ví dụ: Hẹn cà phê cuối tuần"
                    maxLength={120}
                  />
                  <LabeledInput
                    label="Dịp"
                    value={calendarOccasion}
                    onChangeText={setCalendarOccasion}
                    placeholder="Ví dụ: đi làm, hẹn hò..."
                    maxLength={32}
                  />
                  <LabeledInput
                    label="Ghi chú thời tiết"
                    value={calendarWeather}
                    onChangeText={setCalendarWeather}
                    placeholder="Ví dụ: Mát mẻ 22°C"
                    maxLength={120}
                  />
                  <View className="flex-row gap-2">
                    <View style={{ flex: 1 }}>
                      <Button
                        label="Hủy"
                        variant="secondary"
                        fullWidth
                        onPress={() => {
                          setCalendarFormOpen(false);
                          setCalendarFieldError(null);
                          setCalendarError(null);
                        }}
                      />
                    </View>
                    <View style={{ flex: 1 }}>
                      <Button
                        label="Lưu lịch"
                        fullWidth
                        loading={createCalendarMutation.isPending}
                        onPress={() => void handleCreateCalendarEntry()}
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
