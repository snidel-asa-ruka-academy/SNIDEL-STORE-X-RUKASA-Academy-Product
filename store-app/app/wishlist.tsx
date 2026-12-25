import React, { useState } from "react";
import { Pressable, ScrollView, Text, View } from "react-native";
import { Image } from "expo-image";
import { SafeAreaView } from "react-native-safe-area-context";
import { useRouter } from "expo-router";
import { ChevronRight, Heart, Trash2 } from "lucide-react-native";
import { Badge, StateView, TopBar } from "@/components/ui";
import { useAuthStore } from "@/features/auth";
import {
  useRemoveFromWishlistMutation,
  useWishlistQuery,
  type WishlistItem,
} from "@/features/wishlist";
import { formatEditDisplay } from "@/features/catalog/media";
import { formatVnd } from "@/lib/format";
import { isApiError } from "@/types/problemDetail";
import { colors } from "@/theme";

function WishlistRow({
  item,
  onRemove,
}: {
  item: WishlistItem;
  onRemove: (item: WishlistItem) => void;
}) {
  const router = useRouter();

  return (
    <View
      style={{
        backgroundColor: "#FFFFFF",
        borderRadius: 20,
        borderWidth: 1,
        borderColor: colors.border,
        padding: 12,
        gap: 6,
      }}
    >
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`Xem sản phẩm ${item.name}`}
        onPress={() =>
          router.push({
            pathname: "/product/[slug]",
            params: { slug: item.slug },
          })
        }
        style={{ flexDirection: "row", alignItems: "center", gap: 12 }}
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
          {item.primaryImageUrl ? (
            <Image
              source={{ uri: item.primaryImageUrl }}
              style={{ width: "100%", height: "100%" }}
              contentFit="cover"
              accessibilityLabel={item.name}
            />
          ) : null}
        </View>
        <View style={{ flex: 1, gap: 2 }}>
          <Text className="font-sans text-sm text-charcoal" numberOfLines={2}>
            {item.name}
          </Text>
          <Text className="font-sans text-xs text-mocha">{formatVnd(item.basePrice)}</Text>
          {formatEditDisplay(item.editionCode) ? (
            <Text className="font-sans text-xs text-mocha" numberOfLines={1}>
              {formatEditDisplay(item.editionCode)}
            </Text>
          ) : null}
        </View>
        <ChevronRight size={18} color={colors.mocha} strokeWidth={1.8} />
      </Pressable>
      <View className="flex-row items-center justify-between">
        <Badge label="Đã lưu" tone="blush" />
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`Xóa ${item.name} khỏi danh sách yêu thích`}
          onPress={() => onRemove(item)}
          style={{ minHeight: 36, justifyContent: "center", paddingLeft: 8 }}
        >
          <Trash2 size={16} color={colors.error} strokeWidth={1.8} />
        </Pressable>
      </View>
    </View>
  );
}

export default function WishlistScreen() {
  const router = useRouter();
  const profile = useAuthStore((s) => s.profile);
  const wishlistQuery = useWishlistQuery(Boolean(profile));
  const removeMutation = useRemoveFromWishlistMutation();
  const [actionError, setActionError] = useState<string | null>(null);

  const handleRemove = async (item: WishlistItem) => {
    setActionError(null);
    try {
      await removeMutation.mutateAsync(item.productId);
    } catch (error) {
      setActionError(
        isApiError(error)
          ? error.detail
          : "Không thể xóa sản phẩm khỏi danh sách yêu thích. Vui lòng thử lại.",
      );
    }
  };

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
      <TopBar title="Sản phẩm yêu thích" leftMode="back" />

      {!profile ? (
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView
            kind="empty"
            title="Đăng nhập để xem sản phẩm yêu thích"
            message="Đăng nhập để lưu những món bạn thương thầm và theo dõi khi hàng về lại."
            actionLabel="Đăng nhập / Đăng ký"
            onAction={() => router.push("/auth")}
          />
        </View>
      ) : wishlistQuery.isLoading ? (
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView kind="loading" title="Đang tải danh sách yêu thích..." />
        </View>
      ) : wishlistQuery.isError ? (
        <View style={{ flex: 1, justifyContent: "center", padding: 16 }}>
          <StateView
            kind="error"
            title="Không tải được danh sách yêu thích"
            message={
              isApiError(wishlistQuery.error)
                ? wishlistQuery.error.detail
                : "Vui lòng kiểm tra kết nối và thử lại."
            }
            actionLabel="Thử lại"
            onAction={() => void wishlistQuery.refetch()}
          />
        </View>
      ) : (
        <ScrollView
          showsVerticalScrollIndicator={false}
          contentContainerStyle={{ padding: 16, paddingBottom: 32, gap: 14 }}
        >
          <View className="flex-row items-center justify-between">
            <View className="flex-row items-center gap-2">
              <Heart size={16} color={colors.textPrimary} strokeWidth={1.8} />
              <Text className="font-display text-lg text-charcoal">
                Danh sách yêu thích
              </Text>
            </View>
            <Badge
              label={`${wishlistQuery.data?.length ?? 0}`}
              tone="blush"
            />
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

          {(wishlistQuery.data?.length ?? 0) === 0 ? (
            <View style={{ flex: 1, justifyContent: "center", paddingVertical: 32 }}>
              <StateView
                kind="empty"
                title="Chưa có sản phẩm yêu thích nào"
                message="Bấm vào trái tim trên trang sản phẩm để lưu món bạn ưng ý tại đây."
                actionLabel="Khám phá sản phẩm"
                onAction={() => router.push("/(tabs)")}
              />
            </View>
          ) : (
            wishlistQuery.data?.map((item) => (
              <WishlistRow
                key={item.id}
                item={item}
                onRemove={(row) => void handleRemove(row)}
              />
            ))
          )}
        </ScrollView>
      )}
    </SafeAreaView>
  );
}
