import React, { useState } from "react";
import { Platform, Pressable, ScrollView, StyleSheet, Text, View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { Image } from "expo-image";
import { useRouter } from "expo-router";
import * as Clipboard from "expo-clipboard";
import * as ImagePicker from "expo-image-picker";
import { File } from "expo-file-system";
import { QrCode } from "lucide-react-native";
import { Badge, Button, Chip, GarmentArtwork, TopBar } from "@/components/ui";
import {
  formatEditDisplay,
  resolveProductImageSource,
  resolveProductTone,
  useProductsQuery,
} from "@/features/catalog";
import {
  buildPassportUrl,
  inferTryOnImageType,
  MAX_TRYON_IMAGE_BYTES,
  submitTryOn,
  validateTryOnImage,
  type TryOnEditionCode,
  type TryOnImageUpload,
  type TryOnResult,
} from "@/features/tryon/tryonApi";
import { formatVnd } from "@/lib/format";
import { isApiError } from "@/types/problemDetail";
import { SHOWCASE_IMAGES } from "@/ui-preview/showcaseImages";
import { colors, fontFamilies, radii, spacing } from "@/theme";

const EDITIONS: { code: TryOnEditionCode; label: string; accent: string }[] = [
  { code: "1023", label: "1023 · MY SELECT", accent: colors.blush },
  { code: "1201", label: "1201 · HOLIDAY EDITION", accent: colors.lavender },
];

type PickedPhoto = TryOnImageUpload & { previewUri: string };

async function pickPhoto(source: "library" | "camera"): Promise<{ photo?: PickedPhoto; error?: string }> {
  try {
    if (Platform.OS !== "web") {
      const permission =
        source === "camera"
          ? await ImagePicker.requestCameraPermissionsAsync()
          : await ImagePicker.requestMediaLibraryPermissionsAsync();
      if (!permission.granted) {
        return {
          error:
            source === "camera"
              ? "Bạn cần cho phép truy cập camera để chụp ảnh."
              : "Bạn cần cho phép truy cập thư viện ảnh để chọn ảnh.",
        };
      }
    }
    const result =
      source === "camera"
        ? await ImagePicker.launchCameraAsync({ mediaTypes: ["images"], quality: 0.85, allowsEditing: false })
        : await ImagePicker.launchImageLibraryAsync({
            mediaTypes: ["images"],
            quality: 0.85,
            allowsMultipleSelection: false,
          });
    if (result.canceled) return {};
    const asset = result.assets[0];
    if (!asset) return { error: "Ảnh không hợp lệ hoặc rỗng. Vui lòng chọn ảnh khác." };

    const mimeType = inferTryOnImageType(asset);
    let size = asset.file?.size ?? asset.fileSize;
    if (size === undefined && Platform.OS !== "web") {
      try {
        const nativeFile = new File(asset.uri);
        if (nativeFile.exists && nativeFile.size !== null) size = nativeFile.size;
      } catch {
        // Fall back to server-side size validation.
      }
    }
    const picked: PickedPhoto = {
      uri: asset.uri,
      previewUri: asset.uri,
      fileName: asset.fileName ?? undefined,
      mimeType,
      size: size ?? 0,
      file: asset.file,
    };
    const validationError = validateTryOnImage(picked);
    if (validationError) return { error: validationError };
    return { photo: picked };
  } catch {
    return { error: "Không thể mở thư viện ảnh. Vui lòng thử lại." };
  }
}

export default function AiTryOnScreen() {
  const router = useRouter();
  const productsQuery = useProductsQuery({ size: 12 });
  const products = (productsQuery.data?.items ?? []).filter((item) => item.status === "ACTIVE");

  const [edition, setEdition] = useState<TryOnEditionCode>("1023");
  const [selectedSlug, setSelectedSlug] = useState<string | null>(null);
  const [photo, setPhoto] = useState<PickedPhoto | null>(null);
  const [result, setResult] = useState<TryOnResult | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [copied, setCopied] = useState(false);

  const activeProduct = products.find((item) => item.slug === selectedSlug) ?? products[0];
  const activeEdition = EDITIONS.find((item) => item.code === edition) ?? EDITIONS[0];
  const passportUrl = activeProduct ? buildPassportUrl(activeProduct.slug) : null;
  const generatedImage =
    result?.status === "GENERATED" && result.resultImageDataUrl ? result.resultImageDataUrl : null;
  const coverImageSource = generatedImage
    ? { uri: generatedImage }
    : photo
      ? { uri: photo.previewUri }
      : SHOWCASE_IMAGES.tryonOriginal;

  const handlePick = async (source: "library" | "camera") => {
    setError(null);
    setNotice(null);
    const { photo: picked, error: pickError } = await pickPhoto(source);
    if (pickError) {
      setError(pickError);
      return;
    }
    if (!picked) return;
    setPhoto(picked);
    setResult(null);
  };

  const handleTryOn = async () => {
    setError(null);
    setNotice(null);
    if (!photo) {
      setError("Vui lòng chọn ảnh toàn thân của bạn trước khi thử đồ AI.");
      return;
    }
    if (!activeProduct) {
      setError("Chưa chọn được trang phục từ bộ sưu tập. Vui lòng thử lại.");
      return;
    }
    setSubmitting(true);
    try {
      const response = await submitTryOn({
        image: photo,
        productSlug: activeProduct.slug,
        editionCode: edition,
      });
      setResult(response);
      if (response.status !== "GENERATED") {
        setNotice(
          "AI chưa tạo được ảnh thử đồ mới. Bìa tạp chí bên dưới vẫn được ghép từ ảnh của bạn và trang phục đã chọn.",
        );
      }
    } catch (caught) {
      setResult(null);
      if (isApiError(caught) && caught.code === "TRYON_NOT_CONFIGURED") {
        setNotice(
          "Tính năng thử đồ AI chưa được cấu hình trên máy chủ. Bạn vẫn có thể xem và chia sẻ Bìa tạp chí bên dưới.",
        );
      } else if (isApiError(caught)) {
        setNotice(`${caught.detail} Bạn vẫn có thể xem và chia sẻ Bìa tạp chí bên dưới.`);
      } else {
        setNotice(
          caught instanceof Error && caught.message
            ? `${caught.message} Bạn vẫn có thể xem và chia sẻ Bìa tạp chí bên dưới.`
            : "Không thể kết nối dịch vụ thử đồ AI. Bạn vẫn có thể xem và chia sẻ Bìa tạp chí bên dưới.",
        );
      }
    } finally {
      setSubmitting(false);
    }
  };

  const handleCopyPassport = async () => {
    if (!passportUrl) return;
    try {
      await Clipboard.setStringAsync(passportUrl);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      setError("Không thể sao chép liên kết Passport. Vui lòng thử lại.");
    }
  };

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
      <TopBar
        title="Phòng thử đồ AI"
        leftMode="back"
        rightSlot={
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Quét mã QR trang phục"
            onPress={() => router.push("/qr-scanner")}
            style={styles.qrBtn}
          >
            <QrCode size={18} color={colors.charcoal} strokeWidth={1.8} />
          </Pressable>
        }
      />

      <ScrollView showsVerticalScrollIndicator={false} contentContainerStyle={styles.scroll}>
        <View style={styles.coverCard}>
          <View className="flex-row items-center justify-between gap-2">
            <Text style={styles.masthead}>SNIDEL</Text>
            <Badge label={activeEdition.label} tone={edition === "1201" ? "lavender" : "blush"} />
          </View>
          <Text style={styles.issueLine}>THE PERSONAL EDITION · ASA &amp; RUKA</Text>

          <View style={[styles.coverFrame, { backgroundColor: activeEdition.accent }]}>
            <Image
              testID="tryon-cover-image"
              source={coverImageSource}
              style={StyleSheet.absoluteFill}
              contentFit="cover"
              contentPosition="top"
              cachePolicy="memory-disk"
              transition={200}
            />
            <View style={styles.coverTopTag}>
              <Text style={styles.coverTopTagText}>
                {generatedImage ? "AI TRY-ON" : photo ? "ẢNH CỦA BẠN" : "ẢNH MINH HỌA"}
              </Text>
            </View>
            {activeProduct ? (
              <View style={styles.coverProductCard}>
                <GarmentArtwork
                  source={resolveProductImageSource(activeProduct.slug, activeProduct.primaryImageUrl)}
                  tone={resolveProductTone(activeProduct.slug)}
                  aspectRatio={1}
                  borderRadius={12}
                />
                <View style={{ flex: 1, gap: 2 }}>
                  <Text style={styles.coverProductName} numberOfLines={2}>
                    {activeProduct.name}
                  </Text>
                  <Text style={styles.coverProductMeta}>
                    {formatEditDisplay(activeProduct.editionCode, activeProduct.editLabel) ?? activeEdition.label}
                  </Text>
                  <Text style={styles.coverProductPrice}>{formatVnd(activeProduct.basePrice)}</Text>
                </View>
              </View>
            ) : null}
          </View>

          {activeProduct ? (
            <Text style={styles.passportLine} numberOfLines={1}>
              PASSPORT · {activeProduct.slug}
            </Text>
          ) : (
            <Text style={styles.passportLine}>Chưa có sản phẩm từ bộ sưu tập</Text>
          )}
          {result?.stylingCaption ? (
            <Text style={styles.caption}>{result.stylingCaption}</Text>
          ) : null}
        </View>

        {notice ? (
          <View style={styles.noticeBox} accessibilityLiveRegion="polite">
            <Text style={styles.noticeText}>{notice}</Text>
          </View>
        ) : null}
        {error ? (
          <View style={styles.errorBox} accessibilityLiveRegion="assertive">
            <Text style={styles.errorText}>{error}</Text>
          </View>
        ) : null}

        <View style={styles.panel}>
          <Text style={styles.sectionTitle}>1. Ảnh toàn thân của bạn</Text>
          <View className="flex-row gap-2">
            <View style={{ flex: 1 }}>
              <Button
                label="Chọn từ thư viện"
                variant="secondary"
                fullWidth
                onPress={() => handlePick("library")}
              />
            </View>
            <View style={{ flex: 1 }}>
              <Button
                label="Chụp ảnh"
                variant="secondary"
                fullWidth
                onPress={() => handlePick("camera")}
              />
            </View>
          </View>
          <Text style={styles.hint}>
            {photo
              ? "Đã chọn ảnh. Bạn có thể chọn lại ảnh khác nếu muốn."
              : `Hỗ trợ JPG, PNG, WEBP · tối đa ${MAX_TRYON_IMAGE_BYTES / (1024 * 1024)} MB.`}
          </Text>

          <Text style={styles.sectionTitle}>2. Khung ấn phẩm</Text>
          <View className="flex-row flex-wrap gap-2">
            {EDITIONS.map((item) => (
              <Chip
                key={item.code}
                label={item.label}
                active={edition === item.code}
                onPress={() => setEdition(item.code)}
              />
            ))}
          </View>

          <Text style={styles.sectionTitle}>3. Chọn trang phục SNIDEL</Text>
          {productsQuery.isLoading ? (
            <Text style={styles.hint}>Đang tải bộ sưu tập…</Text>
          ) : productsQuery.isError ? (
            <View className="gap-2">
              <Text style={styles.errorText}>Không tải được bộ sưu tập từ máy chủ.</Text>
              <Button label="Thử lại" variant="secondary" onPress={() => void productsQuery.refetch()} />
            </View>
          ) : products.length === 0 ? (
            <Text style={styles.hint}>Hiện chưa có trang phục nào trong bộ sưu tập.</Text>
          ) : (
            <ScrollView
              horizontal
              showsHorizontalScrollIndicator={false}
              contentContainerStyle={{ gap: 10 }}
            >
              {products.map((item) => {
                const active = activeProduct?.slug === item.slug;
                return (
                  <Pressable
                    key={item.id}
                    accessibilityRole="button"
                    accessibilityLabel={`Thử ${item.name}`}
                    accessibilityState={{ selected: active }}
                    onPress={() => {
                      setSelectedSlug(item.slug);
                      setResult(null);
                    }}
                    style={[
                      styles.productTile,
                      active && { borderColor: colors.charcoal, borderWidth: 1.5 },
                    ]}
                  >
                    <GarmentArtwork
                      source={resolveProductImageSource(item.slug, item.primaryImageUrl)}
                      tone={resolveProductTone(item.slug)}
                      aspectRatio={3 / 3.4}
                      borderRadius={14}
                    />
                    <Text style={styles.productName} numberOfLines={2}>
                      {item.name}
                    </Text>
                    <Text style={styles.productPrice}>{formatVnd(item.basePrice)}</Text>
                  </Pressable>
                );
              })}
            </ScrollView>
          )}

          <Button
            label="Thử đồ AI"
            fullWidth
            loading={submitting}
            disabled={!photo || !activeProduct}
            onPress={() => void handleTryOn()}
          />

          <Button
            label={copied ? "Đã sao chép liên kết Passport" : "Sao chép liên kết Passport"}
            variant="secondary"
            fullWidth
            disabled={!passportUrl}
            onPress={() => void handleCopyPassport()}
          />

          {activeProduct ? (
            <Button
              label="Xem trang phục trong bộ sưu tập"
              variant="ghost"
              fullWidth
              onPress={() =>
                router.push({ pathname: "/product/[slug]", params: { slug: activeProduct.slug } })
              }
            />
          ) : null}
        </View>
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  scroll: { paddingBottom: 28, gap: 14 },
  qrBtn: {
    width: 44,
    height: 44,
    borderRadius: radii.pill,
    backgroundColor: "#FFFFFF",
    borderWidth: 1,
    borderColor: colors.border,
    alignItems: "center",
    justifyContent: "center",
  },
  coverCard: {
    marginHorizontal: spacing.md,
    borderRadius: radii.xl,
    backgroundColor: colors.cream,
    borderWidth: 1,
    borderColor: colors.border,
    padding: spacing.md,
    gap: spacing.sm,
  },
  masthead: {
    fontFamily: fontFamilies.displayBold,
    fontSize: 34,
    letterSpacing: 4,
    color: colors.charcoal,
  },
  issueLine: {
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 10,
    letterSpacing: 2,
    color: colors.mocha,
    marginTop: -spacing.sm,
  },
  coverFrame: {
    width: "100%",
    aspectRatio: 3 / 4.1,
    borderRadius: radii.lg,
    overflow: "hidden",
    justifyContent: "flex-end",
  },
  coverTopTag: {
    position: "absolute",
    top: spacing.sm,
    left: spacing.sm,
    paddingHorizontal: spacing.sm,
    paddingVertical: 3,
    borderRadius: radii.pill,
    backgroundColor: "rgba(250, 247, 242, 0.92)",
    borderWidth: 1,
    borderColor: colors.border,
  },
  coverTopTagText: {
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 10,
    letterSpacing: 1.2,
    color: colors.charcoal,
  },
  coverProductCard: {
    flexDirection: "row",
    alignItems: "center",
    gap: spacing.sm,
    margin: spacing.sm,
    padding: spacing.sm,
    borderRadius: radii.md,
    backgroundColor: "rgba(250, 247, 242, 0.95)",
    borderWidth: 1,
    borderColor: colors.border,
  },
  coverProductName: {
    fontFamily: fontFamilies.displaySemiBold,
    fontSize: 14,
    color: colors.charcoal,
  },
  coverProductMeta: {
    fontFamily: fontFamilies.sansMedium,
    fontSize: 10,
    letterSpacing: 0.6,
    color: colors.mocha,
  },
  coverProductPrice: {
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 12,
    color: colors.charcoal,
  },
  passportLine: {
    fontFamily: fontFamilies.sansMedium,
    fontSize: 10,
    letterSpacing: 1.2,
    color: colors.mocha,
  },
  caption: {
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
    lineHeight: 18,
    color: colors.charcoal,
  },
  noticeBox: {
    marginHorizontal: spacing.md,
    padding: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.beige,
    borderWidth: 1,
    borderColor: colors.border,
  },
  noticeText: {
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
    lineHeight: 18,
    color: colors.charcoal,
  },
  errorBox: {
    marginHorizontal: spacing.md,
    padding: spacing.md,
    borderRadius: radii.md,
    backgroundColor: "#FBEAEC",
    borderWidth: 1,
    borderColor: colors.blush,
  },
  errorText: {
    fontFamily: fontFamilies.sansMedium,
    fontSize: 12,
    lineHeight: 18,
    color: colors.error,
  },
  panel: {
    borderTopLeftRadius: radii.sheet,
    borderTopRightRadius: radii.sheet,
    borderTopWidth: 1,
    borderColor: colors.border,
    backgroundColor: "#FFFFFF",
    padding: spacing.lg,
    gap: spacing.md,
  },
  sectionTitle: {
    fontFamily: fontFamilies.displaySemiBold,
    fontSize: 15,
    color: colors.charcoal,
  },
  hint: {
    fontFamily: fontFamilies.sansRegular,
    fontSize: 11,
    lineHeight: 16,
    color: colors.mocha,
  },
  productTile: {
    width: 112,
    borderRadius: radii.lg,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.cream,
    padding: spacing.sm,
    gap: 6,
  },
  productName: {
    fontFamily: fontFamilies.sansMedium,
    fontSize: 11,
    color: colors.charcoal,
  },
  productPrice: {
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 11,
    color: colors.mocha,
  },
});
