import React, { useEffect, useRef, useState } from "react";
import { Pressable, ScrollView, Text, TextInput, View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { useRouter } from "expo-router";
import { Search, SlidersHorizontal, Sparkles, X } from "lucide-react-native";
import {
  Badge,
  Button,
  Chip,
  GarmentArtwork,
  ProductCard,
  StateView,
  TopBar,
} from "@/components/ui";
import {
  formatEditDisplay,
  resolveProductImageSource,
  resolveProductTone,
  searchByVibe,
  useCategoriesQuery,
  useFilterStore,
  useProductsQuery,
  type VibeSearchResponse,
} from "@/features/catalog";
import { formatVnd } from "@/lib/format";
import type { EditLabel } from "@/types/api";
import { isApiError } from "@/types/problemDetail";
import { colors, fontFamilies } from "@/theme";

type QuickChipKey = "ALL" | "1023" | "1201" | EditLabel;

type SearchMode = "keyword" | "vibe";

const FILTER_CHIPS: { key: QuickChipKey; label: string; dot?: string }[] = [
  { key: "ALL", label: "Tất cả" },
  { key: "1023", label: "1023 · SELECT" },
  { key: "1201", label: "1201 · HOLIDAY" },
  { key: "ASA_EDIT", label: "ASA EDIT", dot: colors.blush },
  { key: "RUKA_EDIT", label: "RUKA EDIT", dot: colors.lavender },
  { key: "DUO_EDIT", label: "DUO EDIT", dot: colors.sky },
];

const VIBE_PROMPTS = [
  "Váy đi tiệc tối Đà Lạt trời lạnh",
  "Set công sở thanh lịch tối giản",
  "Ngọt ngào pastel đi hẹn hò",
];

export default function SearchCatalogScreen() {
  const router = useRouter();
  const {
    q,
    categorySlug,
    editionCode,
    editLabel,
    minPrice,
    maxPrice,
    sort,
    setFilter,
    resetFilters,
  } = useFilterStore();

  const [searchInput, setSearchInput] = useState(q);
  const [mode, setMode] = useState<SearchMode>("keyword");
  const [vibeResult, setVibeResult] = useState<VibeSearchResponse | null>(null);
  const [vibeLoading, setVibeLoading] = useState(false);
  const [vibeError, setVibeError] = useState<string | null>(null);
  const vibeRequestId = useRef(0);

  useEffect(() => {
    setSearchInput(q);
  }, [q]);

  useEffect(() => {
    if (mode !== "keyword") {
      return;
    }
    const timer = setTimeout(() => {
      if (searchInput !== q) {
        setFilter({ q: searchInput });
      }
    }, 280);
    return () => clearTimeout(timer);
  }, [searchInput, q, setFilter, mode]);

  const categoriesQuery = useCategoriesQuery();
  const productsQuery = useProductsQuery({
    q,
    categorySlug,
    editionCode,
    editLabel,
    minPrice,
    maxPrice,
    page: 0,
    size: 20,
    sort,
  });

  const items = productsQuery.data?.items ?? [];
  const totalCount = productsQuery.data?.meta.totalElements ?? items.length;
  const rows = Array.from({ length: Math.ceil(items.length / 2) }).map((_, rowIdx) =>
    items.slice(rowIdx * 2, rowIdx * 2 + 2),
  );

  const runVibeSearch = async (rawQuery: string) => {
    const trimmed = rawQuery.trim();
    const requestId = ++vibeRequestId.current;
    if (!trimmed) {
      setVibeResult(null);
      setVibeError("Vui lòng nhập mô tả phong cách hoặc bối cảnh.");
      setVibeLoading(false);
      return;
    }
    setVibeLoading(true);
    setVibeError(null);
    try {
      const response = await searchByVibe(trimmed, 6);
      if (requestId !== vibeRequestId.current) {
        return;
      }
      setVibeResult(response);
    } catch (error) {
      if (requestId !== vibeRequestId.current) {
        return;
      }
      setVibeResult(null);
      setVibeError(
        isApiError(error)
          ? error.detail
          : "Không thể kết nối máy chủ. Vui lòng thử lại.",
      );
    } finally {
      if (requestId === vibeRequestId.current) {
        setVibeLoading(false);
      }
    }
  };

  const handleClearInput = () => {
    setSearchInput("");
    if (mode === "vibe") {
      vibeRequestId.current += 1;
      setVibeResult(null);
      setVibeError(null);
      setVibeLoading(false);
    } else {
      setFilter({ q: "" });
    }
  };

  const isChipActive = (key: QuickChipKey): boolean => {
    if (key === "ALL") {
      return !editionCode && !editLabel;
    }
    if (key === "1023" || key === "1201") {
      return editionCode === key;
    }
    return editLabel === key;
  };

  const handleQuickChip = (key: QuickChipKey) => {
    if (key === "ALL") {
      setFilter({ editionCode: undefined, editLabel: undefined });
      return;
    }
    if (key === "1023" || key === "1201") {
      setFilter({ editionCode: editionCode === key ? undefined : key });
      return;
    }
    setFilter({ editLabel: editLabel === key ? undefined : key });
  };

  const hasAnyFilter = Boolean(
    q.trim() || categorySlug || editionCode || editLabel || minPrice !== undefined || maxPrice !== undefined,
  );

  const vibeItems = vibeResult?.items ?? [];

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
      <TopBar
        title="Tìm kiếm"
        leftMode="back"
        rightSlot={
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Mở bộ lọc chi tiết"
            onPress={() => router.push("/filter")}
            style={{
              width: 44,
              height: 44,
              borderRadius: 9999,
              borderWidth: 1,
              borderColor: colors.border,
              backgroundColor: "#FFFFFF",
              alignItems: "center",
              justifyContent: "center",
            }}
          >
            <SlidersHorizontal size={18} color={colors.textPrimary} strokeWidth={1.8} />
          </Pressable>
        }
      />

      <ScrollView
        showsVerticalScrollIndicator={false}
        contentContainerStyle={{ paddingHorizontal: 16, paddingBottom: 100, gap: 14 }}
      >
        <View
          style={{
            flexDirection: "row",
            backgroundColor: colors.cream,
            borderRadius: 9999,
            borderWidth: 1,
            borderColor: colors.border,
            padding: 4,
            gap: 4,
          }}
        >
          {(
            [
              { key: "keyword", label: "Từ khóa" },
              { key: "vibe", label: "Tìm theo vibe" },
            ] as const
          ).map((tab) => {
            const active = mode === tab.key;
            return (
              <Pressable
                key={tab.key}
                accessibilityRole="button"
                accessibilityLabel={tab.label}
                accessibilityState={{ selected: active }}
                onPress={() => setMode(tab.key)}
                style={{
                  flex: 1,
                  minHeight: 40,
                  borderRadius: 9999,
                  backgroundColor: active ? colors.charcoal : "transparent",
                  flexDirection: "row",
                  alignItems: "center",
                  justifyContent: "center",
                  gap: 6,
                }}
              >
                {tab.key === "vibe" ? (
                  <Sparkles
                    size={14}
                    color={active ? colors.ivory : colors.mocha}
                    strokeWidth={1.8}
                  />
                ) : null}
                <Text
                  className={`font-sans-medium text-sm ${
                    active ? "text-ivory" : "text-mocha"
                  }`}
                >
                  {tab.label}
                </Text>
              </Pressable>
            );
          })}
        </View>

        <View
          style={{
            minHeight: 48,
            borderRadius: 28,
            borderWidth: 1,
            borderColor: colors.border,
            backgroundColor: "#F6E8EB",
            paddingHorizontal: 16,
            flexDirection: "row",
            alignItems: "center",
            gap: 10,
          }}
        >
          <Search size={18} color={colors.textPrimary} strokeWidth={1.8} />
          <TextInput
            value={searchInput}
            onChangeText={setSearchInput}
            onSubmitEditing={() => {
              if (mode === "vibe") {
                void runVibeSearch(searchInput);
              }
            }}
            returnKeyType="search"
            maxLength={240}
            placeholder={
              mode === "vibe"
                ? "Mô tả phong cách hoặc bối cảnh… ví dụ: váy đi tiệc Đà Lạt"
                : "Tìm áo khoác, váy, mã sản phẩm…"
            }
            placeholderTextColor={colors.mocha}
            style={{
              flex: 1,
              fontFamily: fontFamilies.sansRegular,
              fontSize: 14,
              color: colors.textPrimary,
            }}
          />
          {searchInput.length > 0 ? (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Xóa từ khóa tìm kiếm"
              onPress={handleClearInput}
              style={{ minWidth: 32, minHeight: 32, alignItems: "center", justifyContent: "center" }}
            >
              <X size={16} color={colors.mocha} />
            </Pressable>
          ) : null}
        </View>

        {mode === "keyword" ? (
          <>
            <ScrollView
              horizontal
              showsHorizontalScrollIndicator={false}
              contentContainerStyle={{ gap: 8, paddingVertical: 2 }}
            >
              <Chip label="Bộ lọc ▾" active={hasAnyFilter} onPress={() => router.push("/filter")} />
              {FILTER_CHIPS.map((c) => (
                <Chip
                  key={c.key}
                  label={c.label}
                  dotColor={c.dot}
                  active={isChipActive(c.key)}
                  onPress={() => handleQuickChip(c.key)}
                />
              ))}
            </ScrollView>

            {(categoriesQuery.data?.length ?? 0) > 0 ? (
              <ScrollView
                horizontal
                showsHorizontalScrollIndicator={false}
                contentContainerStyle={{ gap: 8 }}
              >
                {categoriesQuery.data?.map((cat) => {
                  const active = categorySlug === cat.slug;
                  return (
                    <Pressable
                      key={cat.id}
                      accessibilityRole="button"
                      accessibilityLabel={`Lọc ${cat.name}`}
                      onPress={() =>
                        setFilter({ categorySlug: active ? undefined : cat.slug })
                      }
                      style={{
                        backgroundColor: active ? colors.charcoal : colors.cream,
                        borderRadius: 14,
                        borderWidth: 1,
                        borderColor: active ? colors.charcoal : colors.border,
                        paddingHorizontal: 14,
                        paddingVertical: 10,
                        alignItems: "center",
                      }}
                    >
                      <Text
                        className={`font-sans text-xs ${
                          active ? "text-ivory" : "text-charcoal"
                        }`}
                        numberOfLines={1}
                      >
                        {cat.name}
                      </Text>
                    </Pressable>
                  );
                })}
              </ScrollView>
            ) : null}

            <View className="flex-row items-center justify-between">
              <Text className="font-sans text-xs text-mocha">
                {productsQuery.isLoading ? "Đang tìm kiếm..." : `${totalCount} sản phẩm`}
              </Text>
              {hasAnyFilter ? (
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel="Xóa tất cả bộ lọc"
                  onPress={() => {
                    setSearchInput("");
                    resetFilters();
                  }}
                  style={{ minHeight: 32, justifyContent: "center" }}
                >
                  <Text className="font-sans text-xs text-mocha underline">Xóa bộ lọc</Text>
                </Pressable>
              ) : null}
            </View>

            {productsQuery.isLoading ? (
              <StateView kind="loading" title="Đang tải danh sách sản phẩm..." />
            ) : productsQuery.isError ? (
              <StateView
                kind="error"
                title="Không tải được kết quả tìm kiếm"
                message={
                  isApiError(productsQuery.error)
                    ? productsQuery.error.detail
                    : "Không thể kết nối máy chủ. Vui lòng thử lại."
                }
                actionLabel="Thử lại"
                onAction={() => void productsQuery.refetch()}
              />
            ) : items.length === 0 ? (
              <StateView
                kind="empty"
                title="Không tìm thấy sản phẩm phù hợp"
                message="Hãy thử đổi từ khóa hoặc đặt lại bộ lọc hiện tại."
                actionLabel="Xóa bộ lọc"
                onAction={() => {
                  setSearchInput("");
                  resetFilters();
                }}
              />
            ) : (
              <View style={{ gap: 20 }}>
                {rows.map((pair, rowIdx) => (
                  <View key={rowIdx} className="flex-row gap-3.5">
                    {pair.map((item) => (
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
                        outOfStockLabel={item.inStock ? undefined : "Hết hàng"}
                        onPress={() =>
                          router.push({
                            pathname: "/product/[slug]",
                            params: { slug: item.slug },
                          })
                        }
                        onQuickAdd={() =>
                          router.push({
                            pathname: "/product/[slug]",
                            params: { slug: item.slug },
                          })
                        }
                      />
                    ))}
                    {pair.length === 1 ? <View style={{ flex: 1 }} /> : null}
                  </View>
                ))}
              </View>
            )}
          </>
        ) : (
          <>
            <View style={{ flexDirection: "row", flexWrap: "wrap", gap: 8 }}>
              {VIBE_PROMPTS.map((prompt) => (
                <Chip
                  key={prompt}
                  label={prompt}
                  active={vibeResult?.query === prompt}
                  onPress={() => {
                    setSearchInput(prompt);
                    void runVibeSearch(prompt);
                  }}
                />
              ))}
            </View>

            {vibeLoading ? (
              <StateView
                kind="loading"
                title="Đang phân tích phong cách..."
                message="Hệ thống đang gợi ý trang phục phù hợp với bối cảnh của bạn."
              />
            ) : vibeError ? (
              <StateView
                kind="error"
                title="Không tìm được gợi ý theo vibe"
                message={vibeError}
                actionLabel="Thử lại"
                onAction={() => void runVibeSearch(searchInput)}
              />
            ) : !vibeResult ? (
              <StateView
                kind="empty"
                title="Mô tả phong cách bạn muốn"
                message="Chọn một gợi ý bên trên hoặc nhập bối cảnh, dịp mặc để nhận gợi ý có giải thích."
              />
            ) : vibeItems.length === 0 ? (
              <StateView
                kind="empty"
                title="Chưa có gợi ý phù hợp"
                message="Thử mô tả rõ hơn dịp mặc, thời tiết hoặc phong cách bạn thích."
              />
            ) : (
              <View style={{ gap: 14 }}>
                <View
                  style={{
                    backgroundColor: colors.cream,
                    borderRadius: 20,
                    borderWidth: 1,
                    borderColor: colors.border,
                    padding: 14,
                    gap: 8,
                  }}
                >
                  <Badge
                    label={vibeResult.mode === "AI_VIBE" ? "AI" : "Từ khóa"}
                    tone={vibeResult.mode === "AI_VIBE" ? "blush" : "cream"}
                  />
                  <Text className="font-sans text-sm text-charcoal">
                    {vibeResult.summary}
                  </Text>
                </View>

                {vibeItems.map((entry) => {
                  const product = entry.product;
                  return (
                    <Pressable
                      key={product.id}
                      accessibilityRole="button"
                      accessibilityLabel={`Xem gợi ý ${product.name}`}
                      onPress={() =>
                        router.push({
                          pathname: "/product/[slug]",
                          params: { slug: product.slug },
                        })
                      }
                      style={({ pressed }) => ({
                        flexDirection: "row",
                        gap: 12,
                        backgroundColor: "#FFFFFF",
                        borderRadius: 20,
                        borderWidth: 1,
                        borderColor: colors.border,
                        padding: 10,
                        opacity: pressed ? 0.9 : 1,
                      })}
                    >
                      <View style={{ width: 92 }}>
                        <GarmentArtwork
                          source={resolveProductImageSource(
                            product.slug,
                            product.primaryImageUrl,
                          )}
                          tone={resolveProductTone(product.slug)}
                          tag={product.inStock ? undefined : "Hết hàng"}
                          aspectRatio={3 / 4.2}
                          borderRadius={16}
                        />
                      </View>
                      <View style={{ flex: 1, gap: 6 }}>
                        <View
                          style={{
                            flexDirection: "row",
                            alignItems: "center",
                            justifyContent: "space-between",
                            gap: 8,
                          }}
                        >
                          <Badge label={`${entry.matchScore}% phù hợp`} tone="charcoal" />
                          {formatEditDisplay(product.editionCode, product.editLabel) ? (
                            <Text className="font-sans text-[11px] text-mocha">
                              {formatEditDisplay(product.editionCode, product.editLabel)}
                            </Text>
                          ) : null}
                        </View>
                        <Text className="font-display text-sm text-charcoal" numberOfLines={2}>
                          {product.name}
                        </Text>
                        <Text className="font-sans text-xs text-charcoal">
                          {formatVnd(product.basePrice)}
                        </Text>
                        {entry.matchReason ? (
                          <Text className="font-sans text-xs text-mocha">
                            {entry.matchReason}
                          </Text>
                        ) : null}
                        {entry.vibeTags.length > 0 ? (
                          <View style={{ flexDirection: "row", flexWrap: "wrap", gap: 6 }}>
                            {entry.vibeTags.map((tag) => (
                              <Badge key={tag} label={tag} tone="cream" />
                            ))}
                          </View>
                        ) : null}
                      </View>
                    </Pressable>
                  );
                })}
              </View>
            )}
          </>
        )}
      </ScrollView>

      <View
        style={{
          position: "absolute",
          left: 16,
          right: 16,
          bottom: 16,
          backgroundColor: colors.cream,
          borderRadius: 24,
          borderWidth: 1,
          borderColor: colors.border,
          padding: 12,
          flexDirection: "row",
          alignItems: "center",
          justifyContent: "space-between",
          gap: 10,
        }}
      >
        <View>
          <Text className="font-sans text-xs text-mocha">Mua sắm SNIDEL</Text>
          <Text className="font-display text-sm text-charcoal">
            Kiểm tra giỏ hàng của bạn
          </Text>
        </View>
        <Button label="Xem giỏ hàng" onPress={() => router.push("/(tabs)/cart")} />
      </View>
    </SafeAreaView>
  );
}
