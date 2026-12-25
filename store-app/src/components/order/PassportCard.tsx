import React from "react";
import { StyleSheet, Text, View } from "react-native";
import { useRouter } from "expo-router";
import { Sparkles } from "lucide-react-native";
import { Badge, Button, GarmentArtwork } from "@/components/ui";
import { getCareGuide } from "@/features/aftersales/careGuide";
import { resolveProductImageSource, resolveProductTone } from "@/features/catalog";
import { formatVnd } from "@/lib/format";
import type { ProductDetail } from "@/types/api";
import { colors, fontFamilies, radii, spacing } from "@/theme";

export interface PassportCardProps {
  product: ProductDetail;
}

const EDITION_LABELS: Record<string, string> = {
  "1023": "1023 · MY SELECT",
  "1201": "1201 · HOLIDAY EDITION",
};

function editionBadge(product: ProductDetail): string {
  const code = product.editionCode ?? "";
  return EDITION_LABELS[code] ?? (code ? `BỘ SƯU TẬP ${code}` : "DIGITAL PRODUCT PASSPORT");
}

function stockSummary(product: ProductDetail): { text: string; inStock: boolean } {
  const active = product.variants.filter((v) => v.status === "ACTIVE");
  const available = active.filter((v) => v.stock > 0);
  if (available.length === 0) {
    return { text: "Tạm hết hàng · Có thể nhận thông báo về hàng", inStock: false };
  }
  const sizes = Array.from(new Set(available.map((v) => v.size)));
  const total = available.reduce((sum, v) => sum + v.stock, 0);
  return { text: `Còn hàng · Size ${sizes.join(", ")} · Tổng ${total} sản phẩm`, inStock: true };
}

export function PassportCard({ product }: PassportCardProps) {
  const router = useRouter();
  const guide = getCareGuide(
    [product.name, product.category?.name, product.description, product.stylingNote]
      .filter(Boolean)
      .join(" "),
  );
  const stock = stockSummary(product);
  const editLabel = product.editLabel ? product.editLabel.replace("_", " ") : null;
  const imageSource = resolveProductImageSource(product.slug, product.images?.[0]?.imageUrl);

  return (
    <View style={styles.card} accessibilityLabel={`Hộ chiếu số sản phẩm ${product.name}`}>
      <View style={styles.headerRow}>
        <Badge label={editionBadge(product)} tone={product.editionCode === "1201" ? "lavender" : "blush"} />
        {editLabel ? <Text style={styles.editLabel}>{editLabel}</Text> : null}
      </View>

      <View style={styles.productRow}>
        <View style={{ width: 96 }}>
          <GarmentArtwork
            source={imageSource}
            tone={resolveProductTone(product.slug)}
            aspectRatio={3 / 3.8}
            borderRadius={18}
          />
        </View>
        <View style={{ flex: 1, gap: 4 }}>
          <Text style={styles.category}>{product.category?.name ?? "SNIDEL STUDIO"}</Text>
          <Text style={styles.name}>{product.name}</Text>
          <Text style={styles.price}>{formatVnd(product.basePrice)}</Text>
          <Text style={[styles.stock, !stock.inStock && styles.stockOut]}>{stock.text}</Text>
        </View>
      </View>

      <View style={styles.section}>
        <Text style={styles.sectionTitle}>Bảo quản chất liệu · {guide.materialLabel}</Text>
        <CareRow label="Giặt" value={guide.washTip} />
        <CareRow label="Phơi" value={guide.dryTip} />
        <CareRow label="Ủi" value={guide.ironTip} />
      </View>

      <View style={styles.section}>
        <View style={styles.sectionHeadingRow}>
          <Sparkles size={14} color={colors.mocha} strokeWidth={1.8} />
          <Text style={styles.sectionTitle}>Gợi ý phối đồ theo mùa</Text>
        </View>
        {guide.pairingIdeas.map((idea, idx) => (
          <View key={idx} style={styles.ideaRow}>
            <Text style={styles.ideaIndex}>{idx + 1}</Text>
            <Text style={styles.ideaText}>{idea}</Text>
          </View>
        ))}
      </View>

      <View style={{ gap: spacing.sm }}>
        <Button
          label="Xem chi tiết sản phẩm"
          fullWidth
          onPress={() =>
            router.push({ pathname: "/product/[slug]", params: { slug: product.slug } })
          }
        />
        <Button
          label="Tra cứu đơn / Đổi size"
          variant="secondary"
          fullWidth
          onPress={() => router.push("/guest-lookup")}
        />
      </View>
    </View>
  );
}

function CareRow({ label, value }: { label: string; value: string }) {
  return (
    <View style={styles.careRow}>
      <Text style={styles.careLabel}>{label}</Text>
      <Text style={styles.careText}>{value}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  card: {
    backgroundColor: "#FFFFFF",
    borderRadius: radii.xl,
    borderWidth: 1,
    borderColor: colors.border,
    padding: spacing.lg,
    gap: spacing.lg,
  },
  headerRow: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    gap: spacing.sm,
  },
  editLabel: {
    fontFamily: fontFamilies.sansMedium,
    fontSize: 11,
    letterSpacing: 0.6,
    color: colors.mocha,
  },
  productRow: {
    flexDirection: "row",
    gap: spacing.md,
    alignItems: "flex-start",
  },
  category: {
    fontFamily: fontFamilies.sansMedium,
    fontSize: 11,
    letterSpacing: 0.8,
    textTransform: "uppercase",
    color: colors.mocha,
  },
  name: {
    fontFamily: fontFamilies.displayBold,
    fontSize: 20,
    lineHeight: 26,
    color: colors.charcoal,
  },
  price: {
    fontFamily: fontFamilies.displayBold,
    fontSize: 18,
    color: colors.charcoal,
  },
  stock: {
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
    lineHeight: 18,
    color: colors.success,
  },
  stockOut: {
    color: colors.error,
  },
  section: {
    backgroundColor: colors.ivory,
    borderRadius: radii.lg,
    padding: spacing.md,
    gap: spacing.sm,
  },
  sectionHeadingRow: {
    flexDirection: "row",
    alignItems: "center",
    gap: 6,
  },
  sectionTitle: {
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 13,
    color: colors.charcoal,
  },
  careRow: {
    flexDirection: "row",
    gap: spacing.sm,
  },
  careLabel: {
    width: 44,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 12,
    color: colors.mocha,
  },
  careText: {
    flex: 1,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
    lineHeight: 18,
    color: colors.charcoal,
  },
  ideaRow: {
    flexDirection: "row",
    gap: spacing.sm,
    alignItems: "flex-start",
  },
  ideaIndex: {
    width: 18,
    height: 18,
    borderRadius: radii.pill,
    backgroundColor: colors.blush,
    textAlign: "center",
    lineHeight: 18,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 11,
    color: colors.charcoal,
  },
  ideaText: {
    flex: 1,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
    lineHeight: 18,
    color: colors.charcoal,
  },
});
