import React, { useState } from "react";
import { Pressable, ScrollView, StyleSheet, Text, View } from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { useRouter } from "expo-router";
import { Image } from "expo-image";
import { ArrowRight, Bell, Mic, QrCode, Search } from "lucide-react-native";
import { BottomScrim, ProductCard, StateView } from "@/components/ui";
import { WeatherMoodStrip } from "@/components/home/WeatherMoodStrip";
import {
  formatEditDisplay,
  resolveCategoryImage,
  resolveProductImageSource,
  resolveProductTone,
  useCategoriesQuery,
  useFilterStore,
  useProductsQuery,
} from "@/features/catalog";
import { isApiError } from "@/types/problemDetail";
import { SHOWCASE_AMBASSADOR_LOOKS } from "@/ui-preview/showcaseData";
import { SHOWCASE_IMAGES } from "@/ui-preview/showcaseImages";
import { colors, fontFamilies } from "@/theme";

export default function StoreHomeScreen() {
  const router = useRouter();
  const insets = useSafeAreaInsets();
  const [edition, setEdition] = useState<"1023" | "1201">("1023");
  const { setFilter, resetFilters } = useFilterStore();

  const categoriesQuery = useCategoriesQuery();
  const productsQuery = useProductsQuery({
    editionCode: edition,
    page: 0,
    size: 6,
    sort: "createdAt,desc",
  });

  const products = productsQuery.data?.items ?? [];
  const productRows = Array.from({ length: Math.ceil(products.length / 2) }).map(
    (_, rowIdx) => products.slice(rowIdx * 2, rowIdx * 2 + 2),
  );
  const ambassadorLooks = SHOWCASE_AMBASSADOR_LOOKS.filter(
    (look) => look.editionCode === edition,
  );

  const openCategorySearch = (categorySlug: string) => {
    resetFilters();
    setFilter({ categorySlug });
    router.push("/search");
  };

  return (
    <View style={{ flex: 1, backgroundColor: colors.background }}>
      <ScrollView
        showsVerticalScrollIndicator={false}
        contentContainerStyle={{ paddingBottom: 36 }}
      >
        <View
          style={{
            width: "100%",
            height: 500,
            borderBottomLeftRadius: 32,
            borderBottomRightRadius: 32,
            overflow: "hidden",
            backgroundColor: colors.charcoal,
            position: "relative",
            justifyContent: "space-between",
          }}
        >
          <Image
            source={edition === "1023" ? SHOWCASE_IMAGES.hero1023 : SHOWCASE_IMAGES.hero1201}
            style={StyleSheet.absoluteFill}
            contentFit="cover"
            contentPosition="top"
            cachePolicy="memory-disk"
            priority="high"
            transition={250}
          />
          <BottomScrim position="top" height={110} maxOpacity={0.34} />
          <BottomScrim position="bottom" height="52%" maxOpacity={0.82} />

          <View
            style={{
              paddingTop: Math.max(insets.top, 12) + 6,
              paddingHorizontal: 16,
              flexDirection: "row",
              alignItems: "center",
              justifyContent: "space-between",
            }}
          >
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Giới thiệu SNIDEL"
              onPress={() => router.push("/onboarding")}
              style={{
                minHeight: 44,
                paddingHorizontal: 14,
                borderRadius: 9999,
                backgroundColor: "rgba(31, 27, 26, 0.34)",
                alignItems: "center",
                justifyContent: "center",
              }}
            >
              <Text
                style={{
                  fontFamily: fontFamilies.logo,
                  fontSize: 20,
                  letterSpacing: 3.4,
                  color: colors.ivory,
                }}
              >
                SNIDEL
              </Text>
            </Pressable>

            <View style={{ flexDirection: "row", alignItems: "center", gap: 8 }}>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Tìm kiếm sản phẩm"
                onPress={() => router.push("/search")}
                hitSlop={4}
                style={styles.glassIconBtn}
              >
                <Search size={18} color={colors.charcoal} strokeWidth={1.9} />
              </Pressable>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Quét mã QR"
                onPress={() => router.push("/qr-scanner")}
                hitSlop={4}
                style={styles.glassIconBtn}
              >
                <QrCode size={18} color={colors.charcoal} strokeWidth={1.9} />
              </Pressable>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Thông báo"
                onPress={() => router.push("/notifications")}
                hitSlop={4}
                style={styles.glassIconBtn}
              >
                <Bell size={18} color={colors.charcoal} strokeWidth={1.9} />
              </Pressable>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Trợ lý giọng nói SNIDEL"
                onPress={() => router.push("/voice-stylist")}
                hitSlop={4}
                style={styles.glassIconBtn}
              >
                <Mic size={18} color={colors.charcoal} strokeWidth={1.9} />
              </Pressable>
            </View>
          </View>

          <View style={{ paddingHorizontal: 20, paddingBottom: 24, gap: 10 }}>
            <View style={{ flexDirection: "row", alignItems: "center", gap: 8 }}>
              {(["1023", "1201"] as const).map((code) => {
                const active = edition === code;
                const label = code === "1023" ? "1023 · MY SELECT" : "1201 · HOLIDAY";
                return (
                  <Pressable
                    key={code}
                    accessibilityRole="button"
                    accessibilityLabel={`Chọn bộ sưu tập ${label}`}
                    onPress={() => setEdition(code)}
                    style={{
                      minHeight: 34,
                      paddingHorizontal: 14,
                      borderRadius: 9999,
                      backgroundColor: active
                        ? colors.ivory
                        : "rgba(31, 27, 26, 0.48)",
                      borderWidth: 1,
                      borderColor: active
                        ? colors.ivory
                        : "rgba(250, 247, 242, 0.45)",
                      justifyContent: "center",
                    }}
                  >
                    <Text
                      style={{
                        fontFamily: fontFamilies.sansSemiBold,
                        fontSize: 11,
                        letterSpacing: 0.6,
                        color: active ? colors.charcoal : colors.ivory,
                      }}
                    >
                      {label}
                    </Text>
                  </Pressable>
                );
              })}
            </View>

            <View style={{ gap: 2 }}>
              <Text
                style={{
                  fontFamily: fontFamilies.sansMedium,
                  fontSize: 11,
                  letterSpacing: 2.2,
                  color: colors.blush,
                }}
              >
                ĐẠI SỨ BỘ SƯU TẬP
              </Text>
              <Text
                style={{
                  fontFamily: fontFamilies.logo,
                  fontSize: 34,
                  lineHeight: 40,
                  letterSpacing: 2.2,
                  color: colors.ivory,
                }}
              >
                ASA & RUKA
              </Text>
              <Text
                style={{
                  fontFamily: fontFamilies.sansRegular,
                  fontSize: 13,
                  color: "rgba(250, 247, 242, 0.88)",
                }}
              >
                Street × Formal · Tokyo Edition
              </Text>
            </View>

            <View style={{ flexDirection: "row", alignItems: "center", gap: 10, marginTop: 4 }}>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Khám phá bộ sưu tập"
                onPress={() => {
                  resetFilters();
                  setFilter({ editionCode: edition });
                  router.push("/search");
                }}
                style={({ pressed }) => ({
                  minHeight: 44,
                  paddingHorizontal: 20,
                  borderRadius: 9999,
                  backgroundColor: colors.ivory,
                  flexDirection: "row",
                  alignItems: "center",
                  gap: 8,
                  opacity: pressed ? 0.88 : 1,
                })}
              >
                <Text
                  style={{
                    fontFamily: fontFamilies.sansSemiBold,
                    fontSize: 13,
                    color: colors.charcoal,
                  }}
                >
                  Khám phá bộ sưu tập
                </Text>
                <ArrowRight size={15} color={colors.charcoal} strokeWidth={2} />
              </Pressable>
            </View>
          </View>
        </View>

        <WeatherMoodStrip />

        <View style={{ marginTop: 28, gap: 14 }}>
          <View style={{ paddingHorizontal: 16 }}>
            <Text className="font-display text-xl text-charcoal">
              Góc nhìn Đại sứ · ASA & RUKA
            </Text>
            <Text className="mt-0.5 font-sans text-xs text-mocha">
              Phong cách tuyển chọn bởi ASA & RUKA
            </Text>
          </View>

          <ScrollView
            horizontal
            showsHorizontalScrollIndicator={false}
            contentContainerStyle={{ paddingHorizontal: 16, gap: 14 }}
          >
            {ambassadorLooks.map((look) => (
              <Pressable
                key={look.id}
                accessibilityRole="button"
                accessibilityLabel={`${look.museTag} - ${look.title}`}
                onPress={() =>
                  router.push({
                    pathname: "/product/[slug]",
                    params: { slug: look.productSlug },
                  })
                }
                style={({ pressed }) => ({
                  width: 264,
                  height: 368,
                  borderRadius: 24,
                  overflow: "hidden",
                  backgroundColor: colors.cream,
                  position: "relative",
                  justifyContent: "space-between",
                  opacity: pressed ? 0.92 : 1,
                })}
              >
                <Image
                  source={look.image}
                  style={StyleSheet.absoluteFill}
                  contentFit="cover"
                  contentPosition="top"
                  cachePolicy="memory-disk"
                  transition={200}
                />
                <BottomScrim position="bottom" height="46%" maxOpacity={0.82} />

                <View style={{ padding: 14, alignItems: "flex-start" }}>
                  <View
                    style={{
                      paddingHorizontal: 12,
                      paddingVertical: 5,
                      borderRadius: 9999,
                      backgroundColor: "rgba(250, 247, 242, 0.9)",
                    }}
                  >
                    <Text
                      style={{
                        fontFamily: fontFamilies.sansSemiBold,
                        fontSize: 10,
                        letterSpacing: 0.9,
                        color: colors.charcoal,
                      }}
                    >
                      {look.museTag}
                    </Text>
                  </View>
                </View>

                <View style={{ padding: 16, gap: 3 }}>
                  <Text
                    style={{
                      fontFamily: fontFamilies.displayBold,
                      fontSize: 18,
                      lineHeight: 22,
                      color: colors.ivory,
                    }}
                    numberOfLines={1}
                  >
                    {look.title}
                  </Text>
                  <Text
                    style={{
                      fontFamily: fontFamilies.sansRegular,
                      fontSize: 12,
                      lineHeight: 16,
                      color: "rgba(250, 247, 242, 0.88)",
                    }}
                    numberOfLines={2}
                  >
                    {look.subtitle}
                  </Text>
                </View>
              </Pressable>
            ))}
          </ScrollView>
        </View>

        <View style={{ paddingHorizontal: 16, marginTop: 28, gap: 12 }}>
          <Text className="font-display text-lg text-charcoal">Danh mục thiết kế</Text>
          {categoriesQuery.isLoading ? (
            <View className="flex-row justify-between gap-2.5">
              {[0, 1, 2, 3].map((idx) => (
                <View
                  key={idx}
                  style={{
                    flex: 1,
                    aspectRatio: 1,
                    borderRadius: 20,
                    backgroundColor: colors.cream,
                  }}
                />
              ))}
            </View>
          ) : categoriesQuery.isError ? (
            <StateView
              kind="error"
              title="Không tải được danh mục"
              message={
                isApiError(categoriesQuery.error)
                  ? categoriesQuery.error.detail
                  : undefined
              }
              actionLabel="Thử lại"
              onAction={() => void categoriesQuery.refetch()}
            />
          ) : (categoriesQuery.data?.length ?? 0) === 0 ? (
            <StateView kind="empty" title="Chưa có danh mục hiển thị" />
          ) : (
            <View className="flex-row justify-between gap-2.5">
              {categoriesQuery.data?.slice(0, 4).map((cat) => {
                const catImage = resolveCategoryImage(cat.slug);
                return (
                  <Pressable
                    key={cat.id}
                    accessibilityRole="button"
                    accessibilityLabel={`Danh mục ${cat.name}`}
                    onPress={() => openCategorySearch(cat.slug)}
                    style={{ flex: 1, alignItems: "center", gap: 8 }}
                  >
                    <View
                      style={{
                        width: "100%",
                        aspectRatio: 1,
                        borderRadius: 20,
                        backgroundColor: colors.cream,
                        alignItems: "center",
                        justifyContent: "center",
                        overflow: "hidden",
                        padding: 8,
                      }}
                    >
                      {catImage ? (
                        <Image
                          source={catImage}
                          style={{ width: 54, height: 54 }}
                          contentFit="contain"
                          cachePolicy="memory-disk"
                        />
                      ) : (
                        <Text className="font-display text-lg text-mocha">
                          {cat.name.slice(0, 1)}
                        </Text>
                      )}
                    </View>
                    <Text className="font-sans text-xs text-charcoal" numberOfLines={1}>
                      {cat.name}
                    </Text>
                  </Pressable>
                );
              })}
            </View>
          )}
        </View>

        <View style={{ paddingHorizontal: 16, marginTop: 28, gap: 16 }}>
          <View className="flex-row items-end justify-between">
            <View>
              <Text className="font-display text-xl text-charcoal">Hàng mới về</Text>
              <Text className="font-sans text-xs text-mocha">
                Thiết kế bộ sưu tập {edition} từ máy chủ SNIDEL
              </Text>
            </View>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Xem tất cả sản phẩm"
              onPress={() => router.push("/search")}
              style={{ minHeight: 44, justifyContent: "center" }}
            >
              <Text className="font-sans text-xs text-mocha underline">Xem tất cả</Text>
            </Pressable>
          </View>

          {productsQuery.isLoading ? (
            <StateView kind="loading" title="Đang tải sản phẩm..." />
          ) : productsQuery.isError ? (
            <StateView
              kind="error"
              title="Không lấy được danh sách sản phẩm"
              message={
                isApiError(productsQuery.error)
                  ? productsQuery.error.detail
                  : "Không thể kết nối đến máy chủ SNIDEL. Vui lòng kiểm tra mạng và thử lại."
              }
              actionLabel="Thử lại"
              onAction={() => void productsQuery.refetch()}
            />
          ) : products.length === 0 ? (
            <StateView
              kind="empty"
              title="Chưa có sản phẩm trong bộ sưu tập này"
              actionLabel="Xem toàn bộ cửa hàng"
              onAction={() => {
                resetFilters();
                router.push("/search");
              }}
            />
          ) : (
            <View style={{ gap: 20 }}>
              {productRows.map((pair, rowIdx) => (
                <View key={rowIdx} style={{ flexDirection: "row", gap: 14 }}>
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
        </View>
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  glassIconBtn: {
    width: 40,
    height: 40,
    borderRadius: 9999,
    backgroundColor: "rgba(250, 247, 242, 0.88)",
    alignItems: "center",
    justifyContent: "center",
  },
});
