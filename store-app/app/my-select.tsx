import React, { useState } from "react";
import { Pressable, ScrollView, Text, View } from "react-native";
import { Image } from "expo-image";
import { SafeAreaView } from "react-native-safe-area-context";
import { useRouter } from "expo-router";
import * as Clipboard from "expo-clipboard";
import {
  Check,
  ChevronDown,
  ChevronUp,
  Copy,
  Plus,
  Trash2,
} from "lucide-react-native";
import { Badge, Button, Chip, LabeledInput, StateView, TopBar } from "@/components/ui";
import { useAuthStore } from "@/features/auth";
import {
  formatEditDisplay,
  resolveProductImageSource,
  useProductsQuery,
} from "@/features/catalog";
import {
  buildLookbookShareUrl,
  useCreateLookbookMutation,
  useDeleteLookbookMutation,
  useMyLookbooksQuery,
  type LookbookEditionCode,
  type LookbookResponse,
} from "@/features/lookbook";
import { formatDateVN, formatVnd } from "@/lib/format";
import { isApiError } from "@/types/problemDetail";
import { colors } from "@/theme";

const MAX_LOOKBOOK_ITEMS = 6;
const MIN_LOOKBOOK_ITEMS = 2;

function sortedItems(lookbook: LookbookResponse) {
  return [...lookbook.items].sort((a, b) => a.displayOrder - b.displayOrder);
}

export default function MySelectScreen() {
  const router = useRouter();
  const profile = useAuthStore((s) => s.profile);
  const myLookbooksQuery = useMyLookbooksQuery(Boolean(profile));
  const productsQuery = useProductsQuery({ size: 24 });
  const createMutation = useCreateLookbookMutation();
  const deleteMutation = useDeleteLookbookMutation();

  const [formOpen, setFormOpen] = useState(false);
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [editionCode, setEditionCode] = useState<LookbookEditionCode | null>(null);
  const [selectedIds, setSelectedIds] = useState<number[]>([]);
  const [formError, setFormError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [actionError, setActionError] = useState<string | null>(null);
  const [confirmDeleteId, setConfirmDeleteId] = useState<number | null>(null);
  const [copiedId, setCopiedId] = useState<number | null>(null);

  const lookbooks = myLookbooksQuery.data ?? [];
  const products = productsQuery.data?.items ?? [];

  const resetForm = () => {
    setTitle("");
    setDescription("");
    setEditionCode(null);
    setSelectedIds([]);
    setFormError(null);
    setFieldErrors({});
  };

  const toggleProduct = (productId: number) => {
    setSelectedIds((prev) => {
      if (prev.includes(productId)) {
        return prev.filter((id) => id !== productId);
      }
      if (prev.length >= MAX_LOOKBOOK_ITEMS) {
        return prev;
      }
      return [...prev, productId];
    });
    setFieldErrors((prev) => {
      if (!prev.productIds) return prev;
      const next = { ...prev };
      delete next.productIds;
      return next;
    });
  };

  const toggleEdition = (code: LookbookEditionCode) => {
    setEditionCode((current) => (current === code ? null : code));
  };

  const handleCreate = async () => {
    setFormError(null);
    const clientErrors: Record<string, string> = {};
    const trimmedTitle = title.trim();
    if (trimmedTitle.length < 3 || trimmedTitle.length > 120) {
      clientErrors.title = "Tiêu đề cần từ 3 đến 120 ký tự.";
    }
    if (
      selectedIds.length < MIN_LOOKBOOK_ITEMS ||
      selectedIds.length > MAX_LOOKBOOK_ITEMS
    ) {
      clientErrors.productIds = "Chọn từ 2 đến 6 sản phẩm cho lookbook.";
    }
    if (Object.keys(clientErrors).length > 0) {
      setFieldErrors(clientErrors);
      return;
    }
    setFieldErrors({});

    try {
      await createMutation.mutateAsync({
        title: trimmedTitle,
        description: description.trim() || null,
        editionCode: editionCode ?? null,
        productIds: selectedIds,
      });
      resetForm();
      setFormOpen(false);
      setActionError(null);
    } catch (error) {
      if (isApiError(error)) {
        setFormError(error.detail);
        const next: Record<string, string> = {};
        if (error.field) next[error.field] = error.detail;
        if (error.errors) Object.assign(next, error.errors);
        setFieldErrors(next);
      } else {
        setFormError("Không thể tạo My Select. Vui lòng thử lại.");
      }
    }
  };

  const handleDelete = async (lookbook: LookbookResponse) => {
    setActionError(null);
    try {
      await deleteMutation.mutateAsync(lookbook.id);
      setConfirmDeleteId(null);
    } catch (error) {
      setActionError(
        isApiError(error)
          ? error.detail
          : "Không thể xóa lookbook. Vui lòng thử lại.",
      );
    }
  };

  const handleCopyShareLink = async (lookbook: LookbookResponse) => {
    setActionError(null);
    try {
      await Clipboard.setStringAsync(buildLookbookShareUrl(lookbook.shareSlug));
      setCopiedId(lookbook.id);
      setTimeout(() => {
        setCopiedId((current) => (current === lookbook.id ? null : current));
      }, 2500);
    } catch {
      setActionError("Không thể sao chép link chia sẻ. Vui lòng thử lại.");
    }
  };

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
      <TopBar title="My Select" leftMode="back" />

      {!profile ? (
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView
            kind="empty"
            title="Đăng nhập để xem My Select của bạn"
            message="Tạo và chia sẻ bộ sưu tập phối đồ yêu thích của bạn cùng SNIDEL."
            actionLabel="Đăng nhập / Đăng ký"
            onAction={() => router.push("/auth")}
          />
        </View>
      ) : myLookbooksQuery.isLoading ? (
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView kind="loading" title="Đang tải My Select..." />
        </View>
      ) : myLookbooksQuery.isError ? (
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView
            kind="error"
            title="Không tải được My Select"
            message={
              isApiError(myLookbooksQuery.error)
                ? myLookbooksQuery.error.detail
                : "Vui lòng kiểm tra kết nối và thử lại."
            }
            actionLabel="Thử lại"
            onAction={() => void myLookbooksQuery.refetch()}
          />
        </View>
      ) : (
        <ScrollView
          showsVerticalScrollIndicator={false}
          contentContainerStyle={{ padding: 16, paddingBottom: 32, gap: 18 }}
        >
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
                formOpen ? "Thu gọn form tạo My Select" : "Tạo My Select mới"
              }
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
                <Text className="font-sans text-sm text-charcoal">Tạo My Select mới</Text>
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
                  paddingTop: 6,
                  gap: 12,
                  borderTopWidth: 1,
                  borderTopColor: colors.border,
                }}
              >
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

                <LabeledInput
                  label="Tiêu đề *"
                  value={title}
                  onChangeText={setTitle}
                  placeholder="Ví dụ: Dạo phố mùa thu"
                  maxLength={120}
                  error={fieldErrors.title}
                />
                <LabeledInput
                  label="Mô tả"
                  value={description}
                  onChangeText={setDescription}
                  placeholder="Cảm hứng phối đồ cho bộ sưu tập này..."
                  maxLength={500}
                  multiline
                  error={fieldErrors.description}
                />

                <View style={{ gap: 8 }}>
                  <Text className="font-sans text-xs text-charcoal">Bộ sưu tập</Text>
                  <View className="flex-row flex-wrap gap-2">
                    <Chip
                      label="1023"
                      active={editionCode === "1023"}
                      onPress={() => toggleEdition("1023")}
                    />
                    <Chip
                      label="1201"
                      active={editionCode === "1201"}
                      onPress={() => toggleEdition("1201")}
                    />
                  </View>
                </View>

                <View style={{ gap: 8 }}>
                  <View className="flex-row items-center justify-between">
                    <Text className="font-sans text-xs text-charcoal">
                      Chọn sản phẩm (2–6)
                    </Text>
                    <Badge label={`${selectedIds.length}/${MAX_LOOKBOOK_ITEMS}`} tone="cream" />
                  </View>
                  {fieldErrors.productIds ? (
                    <Text className="font-sans text-xs text-danger">
                      {fieldErrors.productIds}
                    </Text>
                  ) : null}

                  {productsQuery.isLoading ? (
                    <Text className="font-sans text-xs text-mocha">
                      Đang tải danh sách sản phẩm...
                    </Text>
                  ) : productsQuery.isError ? (
                    <View style={{ gap: 8 }}>
                      <Text className="font-sans text-xs text-danger">
                        {isApiError(productsQuery.error)
                          ? productsQuery.error.detail
                          : "Không lấy được danh sách sản phẩm."}
                      </Text>
                      <Button
                        label="Thử lại"
                        variant="secondary"
                        onPress={() => void productsQuery.refetch()}
                      />
                    </View>
                  ) : products.length === 0 ? (
                    <Text className="font-sans text-xs text-mocha">
                      Chưa có sản phẩm nào để chọn.
                    </Text>
                  ) : (
                    <View style={{ gap: 8 }}>
                      {products.map((product) => {
                        const selected = selectedIds.includes(product.id);
                        const selectionDisabled =
                          !selected && selectedIds.length >= MAX_LOOKBOOK_ITEMS;
                        const imageSource = resolveProductImageSource(
                          product.slug,
                          product.primaryImageUrl,
                        );
                        const editionLabel = formatEditDisplay(
                          product.editionCode,
                          product.editLabel,
                        );
                        return (
                          <Pressable
                            key={product.id}
                            accessibilityRole="button"
                            accessibilityLabel={`${selected ? "Bỏ chọn" : "Chọn"} sản phẩm ${product.name}`}
                            accessibilityState={{ selected, disabled: selectionDisabled }}
                            disabled={selectionDisabled}
                            onPress={() => toggleProduct(product.id)}
                            style={{
                              flexDirection: "row",
                              alignItems: "center",
                              gap: 10,
                              padding: 10,
                              borderRadius: 16,
                              borderWidth: 1,
                              borderColor: selected ? colors.charcoal : colors.border,
                              backgroundColor: selected ? colors.cream : "#FFFFFF",
                              opacity: selectionDisabled ? 0.5 : 1,
                            }}
                          >
                            <View
                              style={{
                                width: 44,
                                height: 44,
                                borderRadius: 10,
                                overflow: "hidden",
                                backgroundColor: colors.cream,
                              }}
                            >
                              {imageSource ? (
                                <Image
                                  source={imageSource}
                                  style={{ width: "100%", height: "100%" }}
                                  contentFit="cover"
                                  accessibilityLabel={product.name}
                                />
                              ) : null}
                            </View>
                            <View style={{ flex: 1, gap: 2 }}>
                              <Text
                                className="font-sans text-sm text-charcoal"
                                numberOfLines={1}
                              >
                                {product.name}
                              </Text>
                              <Text className="font-sans text-xs text-mocha">
                                {[editionLabel, formatVnd(product.basePrice)]
                                  .filter(Boolean)
                                  .join(" · ")}
                              </Text>
                            </View>
                            <View
                              style={{
                                width: 24,
                                height: 24,
                                borderRadius: 9999,
                                borderWidth: 1,
                                borderColor: selected ? colors.charcoal : colors.border,
                                backgroundColor: selected ? colors.charcoal : "transparent",
                                alignItems: "center",
                                justifyContent: "center",
                              }}
                            >
                              {selected ? (
                                <Check size={14} color={colors.ivory} strokeWidth={2.2} />
                              ) : null}
                            </View>
                          </Pressable>
                        );
                      })}
                    </View>
                  )}
                </View>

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
                      label="Tạo My Select"
                      fullWidth
                      loading={createMutation.isPending}
                      onPress={() => void handleCreate()}
                    />
                  </View>
                </View>
              </View>
            ) : null}
          </View>

          {actionError ? (
            <View
              style={{
                borderRadius: 12,
                backgroundColor: "#FDF2F3",
                borderWidth: 1,
                borderColor: colors.error,
                padding: 10,
              }}
            >
              <Text className="font-sans text-xs text-danger">{actionError}</Text>
            </View>
          ) : null}

          <View style={{ gap: 10 }}>
            <View className="flex-row items-center justify-between">
              <Text className="font-display text-lg text-charcoal">
                Lookbook của tôi
              </Text>
              <Badge label={`${lookbooks.length}`} tone="blush" />
            </View>

            {lookbooks.length === 0 ? (
              <StateView
                kind="empty"
                title="Chưa có My Select nào"
                message="Bấm “Tạo My Select mới” để chọn 2–6 sản phẩm yêu thích và chia sẻ bộ sưu tập của bạn."
              />
            ) : (
              lookbooks.map((lookbook) => {
                const items = sortedItems(lookbook);
                const isCopied = copiedId === lookbook.id;
                return (
                  <View
                    key={lookbook.id}
                    style={{
                      backgroundColor: "#FFFFFF",
                      borderRadius: 20,
                      borderWidth: 1,
                      borderColor: colors.border,
                      padding: 14,
                      gap: 10,
                    }}
                  >
                    <View className="flex-row items-start justify-between gap-2">
                      <View style={{ flex: 1, gap: 6 }}>
                        <Text className="font-display text-lg text-charcoal">
                          {lookbook.title}
                        </Text>
                        <View className="flex-row flex-wrap gap-2">
                          {lookbook.editionCode ? (
                            <Badge label={`Edition ${lookbook.editionCode}`} tone="blush" />
                          ) : null}
                          <Badge label={`${items.length} sản phẩm`} tone="cream" />
                          <Badge label={`${lookbook.viewCount} lượt xem`} tone="sky" />
                        </View>
                      </View>
                      <Pressable
                        accessibilityRole="button"
                        accessibilityLabel={`Xóa lookbook ${lookbook.title}`}
                        disabled={deleteMutation.isPending}
                        onPress={() => setConfirmDeleteId(lookbook.id)}
                        style={{ minHeight: 36, justifyContent: "center", paddingLeft: 8 }}
                      >
                        <Trash2 size={16} color={colors.error} strokeWidth={1.8} />
                      </Pressable>
                    </View>

                    {lookbook.description ? (
                      <Text className="font-sans text-xs leading-5 text-mocha">
                        {lookbook.description}
                      </Text>
                    ) : null}

                    <View className="flex-row items-center gap-2">
                      {items.slice(0, 6).map((item) => {
                        const imageSource = resolveProductImageSource(
                          item.slug,
                          item.primaryImageUrl,
                        );
                        return (
                          <View
                            key={item.productId}
                            style={{
                              width: 48,
                              height: 48,
                              borderRadius: 12,
                              overflow: "hidden",
                              backgroundColor: colors.cream,
                              borderWidth: 1,
                              borderColor: colors.border,
                            }}
                          >
                            {imageSource ? (
                              <Image
                                source={imageSource}
                                style={{ width: "100%", height: "100%" }}
                                contentFit="cover"
                                accessibilityLabel={item.name}
                              />
                            ) : null}
                          </View>
                        );
                      })}
                      <View style={{ flex: 1, alignItems: "flex-end" }}>
                        <Text className="font-sans text-xs text-mocha">
                          {formatDateVN(lookbook.createdAt)}
                        </Text>
                        <Text className="font-sans text-sm text-charcoal">
                          {formatVnd(lookbook.totalPrice)}
                        </Text>
                      </View>
                    </View>

                    <Pressable
                      accessibilityRole="button"
                      accessibilityLabel={`Sao chép link chia sẻ lookbook ${lookbook.title}`}
                      onPress={() => void handleCopyShareLink(lookbook)}
                      style={{
                        minHeight: 44,
                        borderRadius: 9999,
                        backgroundColor: isCopied ? colors.mint : colors.charcoal,
                        flexDirection: "row",
                        alignItems: "center",
                        justifyContent: "center",
                        gap: 6,
                      }}
                    >
                      {isCopied ? (
                        <Check size={15} color={colors.charcoal} strokeWidth={2} />
                      ) : (
                        <Copy size={15} color={colors.ivory} strokeWidth={1.9} />
                      )}
                      <Text
                        style={{
                          color: isCopied ? colors.charcoal : colors.ivory,
                          fontSize: 13,
                        }}
                        className="font-sans text-xs"
                      >
                        {isCopied ? "Đã sao chép link" : "Sao chép link chia sẻ"}
                      </Text>
                    </Pressable>

                    {confirmDeleteId === lookbook.id ? (
                      <View
                        style={{
                          paddingTop: 8,
                          borderTopWidth: 1,
                          borderTopColor: colors.border,
                          gap: 8,
                        }}
                      >
                        <Text className="font-sans text-xs text-charcoal">
                          Xóa lookbook này? Link chia sẻ sẽ ngừng hoạt động.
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
                              onPress={() => void handleDelete(lookbook)}
                            />
                          </View>
                        </View>
                      </View>
                    ) : null}
                  </View>
                );
              })
            )}
          </View>
        </ScrollView>
      )}
    </SafeAreaView>
  );
}
