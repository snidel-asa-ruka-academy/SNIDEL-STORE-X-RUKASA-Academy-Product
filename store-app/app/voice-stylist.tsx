import React, { useEffect, useMemo, useState } from "react";
import { ActivityIndicator, KeyboardAvoidingView, Platform, Pressable, ScrollView, StyleSheet, Text, TextInput, View } from "react-native";
import { Image } from "expo-image";
import { useRouter } from "expo-router";
import { SafeAreaView } from "react-native-safe-area-context";
import { BellRing, Check, ImagePlus, Camera, Mic, Send, ShoppingBag, Sparkles, Square, Volume2, X } from "lucide-react-native";
import { TopBar } from "@/components/ui/TopBar";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import { useVoiceStylist, type VoicePickedImage } from "@/features/voice";
import type { VoiceComparisonCard, VoiceOutfitCard, VoiceOutfitItem, VoiceOutfitItemVariant } from "@/features/voice";
import { useAuthStore } from "@/features/auth";
import { useAddCartItemMutation, useGuestCartStore } from "@/features/cart";
import { resolveProductImageSource } from "@/features/catalog";
import { formatVnd } from "@/lib/format";
import { isApiError } from "@/types/problemDetail";
import { colors, fontFamilies, radii, spacing } from "@/theme";

const suggestions = [
  "Gợi ý một set đồ đi làm thanh lịch",
  "Áo cardigan nào hợp với chân váy xếp ly?",
  "Tư vấn màu sắc cho buổi hẹn cuối tuần",
];

function resolveInitialVariantId(item: VoiceOutfitItem): number {
  return (
    item.variants.find((candidate) => candidate.variantId === item.selectedVariantId)?.variantId ??
    item.variants.find((candidate) => candidate.stock > 0)?.variantId ??
    item.variants[0]?.variantId ??
    item.selectedVariantId
  );
}

function OutfitLookbookCard({
  outfit,
  onOpenProduct,
  onAddOutfitToCart,
}: {
  outfit: VoiceOutfitCard;
  onOpenProduct: (slug: string) => void;
  onAddOutfitToCart: (outfit: VoiceOutfitCard, selectedVariantIds?: Record<number, number>) => Promise<unknown>;
}) {
  const [selectedByProduct, setSelectedByProduct] = useState<Record<number, number>>(() =>
    Object.fromEntries(outfit.items.map((item) => [item.productId, resolveInitialVariantId(item)])),
  );
  const [adding, setAdding] = useState(false);

  const selectedRows = useMemo(
    () =>
      outfit.items.map((item) => {
        const selectedId = selectedByProduct[item.productId] ?? resolveInitialVariantId(item);
        const variant =
          item.variants.find((candidate) => candidate.variantId === selectedId) ??
          item.variants.find((candidate) => candidate.variantId === item.selectedVariantId) ??
          item.variants[0];
        const sizes = Array.from(new Set(item.variants.map((candidate) => candidate.size)));
        return { item, variant, sizes };
      }),
    [outfit.items, selectedByProduct],
  );

  const totalPrice = selectedRows.reduce((sum, { item, variant }) => sum + (variant?.price ?? item.basePrice), 0);
  const allSelectedInStock =
    selectedRows.length > 0 && selectedRows.every(({ variant }) => variant !== undefined && variant.stock > 0);

  const selectVariant = (item: VoiceOutfitItem, variant: VoiceOutfitItemVariant) => {
    if (variant.stock <= 0) return;
    setSelectedByProduct((current) => ({ ...current, [item.productId]: variant.variantId }));
  };

  const selectSize = (item: VoiceOutfitItem, size: string, currentVariant?: VoiceOutfitItemVariant) => {
    const matches = item.variants.filter((candidate) => candidate.size === size);
    if (matches.length === 0) return;
    const next =
      matches.find((candidate) => candidate.stock > 0 && candidate.colorName === currentVariant?.colorName) ??
      matches.find((candidate) => candidate.stock > 0) ??
      matches.find((candidate) => candidate.colorName === currentVariant?.colorName) ??
      matches[0];
    if (next) selectVariant(item, next);
  };

  const handleAddSet = async () => {
    if (adding || !allSelectedInStock) return;
    setAdding(true);
    try {
      await onAddOutfitToCart(outfit, selectedByProduct);
    } finally {
      setAdding(false);
    }
  };

  return (
    <View accessibilityLabel={`Lookbook: ${outfit.title}`} style={styles.editorialCard}>
      <View style={styles.cardLabelRow}>
        <Sparkles size={12} color={colors.mocha} strokeWidth={1.8} />
        <Text style={styles.cardLabel}>Lookbook</Text>
      </View>
      <Text style={styles.cardTitle}>{outfit.title}</Text>
      {outfit.reason ? <Text style={styles.cardReason}>{outfit.reason}</Text> : null}

      <View style={styles.outfitList}>
        {selectedRows.map(({ item, variant, sizes }) => (
          <View key={item.productId} style={styles.outfitRow}>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={`Xem ${item.productName}`}
              onPress={() => onOpenProduct(item.slug)}
              style={styles.outfitThumb}
            >
              <Image source={resolveProductImageSource(item.slug, item.imageUrl)} style={styles.outfitImage} contentFit="cover" cachePolicy="memory-disk" />
            </Pressable>
            <View style={styles.outfitInfo}>
              <View style={styles.outfitHeader}>
                <Pressable accessibilityRole="button" onPress={() => onOpenProduct(item.slug)} style={{ flex: 1 }}>
                  <Text style={styles.outfitName}>{item.productName}</Text>
                </Pressable>
                <Text style={styles.outfitPrice}>{formatVnd(variant?.price ?? item.basePrice)}</Text>
              </View>
              {variant ? (
                <View style={styles.outfitColorRow}>
                  {variant.colorHex ? <View style={[styles.colorDot, { backgroundColor: variant.colorHex }]} /> : null}
                  <Text style={styles.outfitMeta}>{variant.colorName}</Text>
                </View>
              ) : null}
              <View accessibilityLabel={`Chọn size cho ${item.productName}`} style={styles.sizeRow}>
                {sizes.map((size) => {
                  const sizeVariants = item.variants.filter((candidate) => candidate.size === size);
                  const available = sizeVariants.some((candidate) => candidate.stock > 0);
                  const selected = variant?.size === size;
                  return (
                    <Pressable
                      key={size}
                      accessibilityRole="button"
                      accessibilityState={{ selected, disabled: !available }}
                      disabled={!available}
                      onPress={() => selectSize(item, size, variant)}
                      style={[styles.sizePill, selected && styles.sizePillSelected, !available && styles.sizePillUnavailable]}
                    >
                      <Text style={[styles.sizePillText, selected && styles.sizePillTextSelected, !available && styles.sizePillTextUnavailable]}>{size}</Text>
                    </Pressable>
                  );
                })}
              </View>
            </View>
          </View>
        ))}
      </View>

      <View style={styles.cardDivider} />
      <View style={styles.totalRow}>
        <Text style={styles.totalLabel}>Tổng set</Text>
        <Text style={styles.totalValue}>{formatVnd(totalPrice)}</Text>
      </View>
      {!allSelectedInStock ? <Text style={styles.stockWarning}>Một số món đã chọn đang hết hàng. Chọn size khác giúp mình nhé.</Text> : null}
      <Button
        label="Thêm cả set vào giỏ"
        fullWidth
        loading={adding}
        disabled={!allSelectedInStock}
        onPress={() => void handleAddSet()}
        style={{ marginTop: spacing.sm }}
      />
    </View>
  );
}

function ComparisonTableCard({
  comparison,
  onOpenProduct,
}: {
  comparison: VoiceComparisonCard;
  onOpenProduct: (slug: string) => void;
}) {
  return (
    <View accessibilityLabel={`So sánh: ${comparison.title}`} style={styles.editorialCard}>
      <View style={styles.cardLabelRow}>
        <Sparkles size={12} color={colors.mocha} strokeWidth={1.8} />
        <Text style={styles.cardLabel}>So sánh</Text>
      </View>
      <Text style={styles.cardTitle}>{comparison.title}</Text>
      <View style={styles.compareList}>
        {comparison.items.map((item) => (
          <View key={item.slug} style={styles.compareRow}>
            <View style={styles.compareHeader}>
              <Image source={resolveProductImageSource(item.slug, item.primaryImageUrl)} style={styles.compareImage} contentFit="cover" cachePolicy="memory-disk" />
              <View style={{ flex: 1, gap: 4 }}>
                <Text style={styles.outfitName}>{item.name}</Text>
                <Text style={styles.comparePrice}>{formatVnd(item.basePrice)}</Text>
                <View style={styles.compareMetaRow}>
                  <Badge label={item.inStock ? "Còn hàng" : "Hết hàng"} tone={item.inStock ? "mint" : "cream"} />
                  <Text style={styles.outfitMeta}>Edition {item.editionCode ?? "—"}</Text>
                </View>
              </View>
            </View>
            <Text style={styles.compareHighlight}>{item.highlight ?? "—"}</Text>
            <Pressable accessibilityRole="button" onPress={() => onOpenProduct(item.slug)} style={styles.compareLink}>
              <Text style={styles.compareLinkText}>Xem sản phẩm</Text>
            </Pressable>
          </View>
        ))}
      </View>
    </View>
  );
}

export default function VoiceStylistScreen() {
  const router = useRouter();
  const profile = useAuthStore((s) => s.profile);
  const addCartItemMutation = useAddCartItemMutation();
  const addGuestItem = useGuestCartStore((s) => s.addItem);
  const [text, setText] = useState("");
  const [edition, setEdition] = useState<string | undefined>(undefined);
  const [pendingImage, setPendingImage] = useState<VoicePickedImage | null>(null);
  const [sendingImage, setSendingImage] = useState(false);
  const voice = useVoiceStylist(edition, {
    onOpenProduct: (slug) => router.push({ pathname: "/product/[slug]", params: { slug } }),
    onAddToCart: async (action) => {
      const message = `Đã thêm ${action.productName} (${action.colorName} · ${action.size} ×${action.quantity}) vào giỏ hàng.`;
      if (profile) {
        try { await addCartItemMutation.mutateAsync({ variantId: action.variantId, quantity: action.quantity }); return { ok: true, message }; }
        catch (err) { return { ok: false, message: isApiError(err) ? err.detail : "Không thể thêm vào giỏ hàng. Bạn có thể mở trang sản phẩm để chọn lại." }; }
      }
      const imageUrl = action.imageUrl && !action.imageUrl.startsWith("https://snidel.com/assets/") ? action.imageUrl : null;
      addGuestItem({ variantId: action.variantId, productId: action.productId, productName: action.productName, productSlug: action.slug, sku: action.sku, colorName: action.colorName, colorHex: action.colorHex ?? null, size: action.size, imageUrl, unitPrice: action.unitPrice, quantity: action.quantity, availableStock: action.availableStock });
      return { ok: true, message };
    },
  });
  const busy = voice.state === "processing" || voice.state === "speaking";
  const statusLabel = voice.state === "recording" ? "Đang nghe…" : voice.state === "processing" ? "Đang suy nghĩ…" : voice.state === "speaking" ? "Đang trả lời…" : "";
  const configured = voice.status?.enabled && voice.status.sttConfigured && voice.status.llmConfigured && voice.status.ttsConfigured;

  const handleAttach = async (source: "library" | "camera") => {
    if (busy || sendingImage || voice.state === "recording") return;
    const picked = await voice.pickImage(source);
    if (picked) setPendingImage(picked);
  };

  const send = () => {
    if (pendingImage) {
      if (busy || sendingImage) return;
      const question = text.trim();
      setSendingImage(true);
      void voice.sendImage(pendingImage, question).then((ok) => {
        setSendingImage(false);
        if (ok) {
          setPendingImage(null);
          setText("");
        }
      });
      return;
    }
    const message = text.trim();
    if (!message) return;
    setText("");
    void voice.submitText(message);
  };

  const canSend = Boolean(pendingImage) || Boolean(text.trim());
  const sendDisabled = !canSend || busy || sendingImage;

  return (
    <SafeAreaView style={styles.screen} edges={["top", "bottom"]}>
    <KeyboardAvoidingView style={styles.screen} behavior={Platform.OS === "ios" ? "padding" : undefined}>
      <TopBar title="Trợ lý giọng nói" leftMode="back" />
      <View style={styles.editions}>
        {[{ label: "Tất cả", code: undefined }, { label: "1023", code: "1023" }, { label: "1201", code: "1201" }].map((item) => (
          <Pressable key={item.label} accessibilityRole="button" accessibilityState={{ selected: edition === item.code }} onPress={() => setEdition(item.code)} style={[styles.edition, edition === item.code && styles.editionActive]}>
            <Text style={[styles.editionText, edition === item.code && styles.editionTextActive]}>{item.label}</Text>
          </Pressable>
        ))}
      </View>

      {voice.loadingStatus ? (
        <View style={styles.centerState}><ActivityIndicator color={colors.mocha} /><Text style={styles.bodyText}>Đang kiểm tra trạng thái dịch vụ…</Text></View>
      ) : voice.statusError ? (
        <View style={styles.centerState}>
          <Text style={styles.heading}>Không lấy được trạng thái dịch vụ</Text><Text style={styles.bodyText}>{voice.statusError}</Text>
          <Pressable accessibilityRole="button" onPress={() => void voice.loadStatus()} style={styles.retry}><Text style={styles.retryText}>Thử lại</Text></Pressable>
        </View>
      ) : (
        <>
          {!configured && <View style={styles.notice}><Text style={styles.noticeTitle}>Dịch vụ giọng nói chưa sẵn sàng</Text><Text style={styles.bodyText}>Một số API key chưa được cấu hình. Bạn vẫn có thể nhập câu hỏi; âm thanh sẽ chỉ phát khi dịch vụ được bật đầy đủ.</Text></View>}
          <ScrollView style={styles.conversation} contentContainerStyle={styles.conversationContent} keyboardShouldPersistTaps="handled">
            {voice.messages.length === 0 ? (
              <View style={styles.greeting}>
                <View style={styles.greetingIcon}><Volume2 size={22} color={colors.mocha} strokeWidth={1.7} /></View>
                <Text style={styles.heading}>Xin chào, mình có thể giúp gì?</Text>
                <Text style={[styles.bodyText, { textAlign: "center" }]}>Cùng tìm một thiết kế phù hợp với phong cách của bạn.</Text>
                <View style={styles.suggestions}>{suggestions.map((suggestion) => <Pressable key={suggestion} accessibilityRole="button" onPress={() => void voice.submitText(suggestion)} style={styles.suggestion}><Text style={styles.suggestionText}>{suggestion}</Text></Pressable>)}</View>
              </View>
            ) : voice.messages.map((message) => (
              <View key={message.id} style={[styles.message, message.role === "user" ? styles.userMessage : styles.assistantMessage]}>
                <Text style={[styles.messageLabel, message.role === "user" && styles.userMessageLabel]}>{message.role === "user" ? "BẠN" : "STYLIST"}</Text>
                <Text style={[styles.messageText, message.role === "user" && styles.userMessageText]}>{message.content}</Text>
                {message.sttProvider && <Text style={[styles.provider, message.role === "user" && styles.userProvider]}>Nhận diện: {message.sttProvider}</Text>}
                {message.role === "assistant" && !!message.products?.length && <View style={styles.productList}>{message.products.map((p) => <Pressable key={p.id} accessibilityRole="button" accessibilityLabel={`Xem ${p.name}`} onPress={() => { voice.stopAll(); router.push({ pathname: "/product/[slug]", params: { slug: p.slug } }); }} style={styles.productCard}>
                  <Image source={resolveProductImageSource(p.slug, p.primaryImageUrl)} style={styles.productImage} contentFit="cover" cachePolicy="memory-disk" />
                  <View style={styles.productInfo}><Text numberOfLines={2} style={styles.productName}>{p.name}</Text><Text style={styles.productPrice}>{formatVnd(p.basePrice)}</Text><Text style={styles.productMeta}>{p.editionCode ? `${p.editionCode} · ` : ""}{p.inStock ? "Còn hàng" : "Hết hàng"}</Text></View>
                  <Text style={styles.productLink}>Xem ›</Text>
                </Pressable>)}</View>}
                {message.role === "assistant" && message.outfit && message.outfit.items.length > 0 ? (
                  <OutfitLookbookCard
                    outfit={message.outfit}
                    onOpenProduct={(slug) => { voice.stopAll(); router.push({ pathname: "/product/[slug]", params: { slug } }); }}
                    onAddOutfitToCart={voice.addOutfitToCart}
                  />
                ) : null}
                {message.role === "assistant" && message.comparison && message.comparison.items.length > 0 ? (
                  <ComparisonTableCard
                    comparison={message.comparison}
                    onOpenProduct={(slug) => { voice.stopAll(); router.push({ pathname: "/product/[slug]", params: { slug } }); }}
                  />
                ) : null}
              </View>
            ))}
            {voice.pendingOpenAction && <View style={styles.actionBanner}><Text style={styles.actionText}>{`Sắp mở ${voice.pendingOpenAction.productName} sau khi đọc xong…`}</Text><View style={styles.bannerActions}><Pressable accessibilityRole="button" onPress={voice.confirmPendingActionNow} style={styles.bannerButton}><Text style={styles.bannerButtonText}>Mở ngay</Text></Pressable><Pressable accessibilityRole="button" onPress={voice.cancelPendingAction} style={styles.bannerButton}><Text style={styles.bannerButtonText}>Hủy</Text></Pressable></View></View>}
            {voice.actionFeedback && <View style={[styles.actionBanner, voice.actionFeedback.kind === "error" && styles.feedbackError]}><Text style={[styles.actionText, voice.actionFeedback.kind === "error" && styles.errorText]}>{voice.actionFeedback.text}</Text><View style={styles.bannerActions}>{voice.actionFeedback.canViewCart && <Pressable accessibilityRole="button" onPress={() => { voice.stopAll(); router.push("/(tabs)/cart"); }} style={styles.bannerButton}><Text style={styles.bannerButtonText}>Xem giỏ hàng</Text></Pressable>}{voice.actionFeedback.slug && <Pressable accessibilityRole="button" onPress={() => { voice.stopAll(); router.push({ pathname: "/product/[slug]", params: { slug: voice.actionFeedback!.slug! } }); }} style={styles.bannerButton}><Text style={styles.bannerButtonText}>Xem sản phẩm</Text></Pressable>}<Pressable accessibilityRole="button" onPress={voice.dismissActionFeedback} style={styles.bannerButton}><Text style={styles.bannerButtonText}>Đóng</Text></Pressable></View></View>}
            {statusLabel ? <View style={styles.liveStatus}><ActivityIndicator size="small" color={colors.mocha} /><Text style={styles.bodyText}>{sendingImage ? "Đang tải ảnh…" : statusLabel}</Text></View> : null}
            {voice.error ? <View style={styles.errorBox}><Text style={styles.errorText}>{voice.error}</Text></View> : null}
          </ScrollView>
        </>
      )}

      <View style={styles.controls}>
        {pendingImage ? (
          <View style={styles.imageChip}>
            <Image source={{ uri: pendingImage.previewUri }} style={styles.imagePreview} contentFit="cover" />
            <View style={{ flex: 1, gap: 2 }}>
              <Text numberOfLines={1} style={styles.imageName}>{pendingImage.fileName ?? "Ảnh đính kèm"}</Text>
              <Text style={styles.imageMeta}>{pendingImage.size > 0 ? `${Math.max(1, Math.round(pendingImage.size / 1024))} KB` : "Sẵn sàng gửi"}</Text>
            </View>
            <Pressable accessibilityRole="button" accessibilityLabel="Bỏ ảnh đính kèm" disabled={sendingImage} onPress={() => setPendingImage(null)} style={styles.imageRemove}>
              <X size={16} color={colors.charcoal} strokeWidth={1.8} />
            </Pressable>
          </View>
        ) : null}
        <View style={styles.inputRow}>
          <Pressable accessibilityRole="button" accessibilityLabel="Chọn ảnh từ thư viện" disabled={busy || sendingImage || voice.state === "recording"} onPress={() => void handleAttach("library")} style={[styles.attachButton, (busy || sendingImage || voice.state === "recording") && styles.disabled]}>
            <ImagePlus size={20} color={colors.charcoal} strokeWidth={1.7} />
          </Pressable>
          <Pressable accessibilityRole="button" accessibilityLabel="Chụp ảnh" disabled={busy || sendingImage || voice.state === "recording"} onPress={() => void handleAttach("camera")} style={[styles.attachButton, (busy || sendingImage || voice.state === "recording") && styles.disabled]}>
            <Camera size={20} color={colors.charcoal} strokeWidth={1.7} />
          </Pressable>
          <TextInput accessibilityLabel="Tin nhắn cho stylist" value={text} onChangeText={setText} onSubmitEditing={send} returnKeyType="send" placeholder={pendingImage ? "Thêm mô tả cho ảnh (tùy chọn)…" : "Nhập câu hỏi của bạn…"} placeholderTextColor={colors.mocha} editable={!sendingImage} style={styles.input} />
          <Pressable accessibilityRole="button" accessibilityLabel={sendingImage ? "Đang tải ảnh" : "Gửi tin nhắn"} disabled={sendDisabled} onPress={send} style={[styles.sendButton, sendDisabled && styles.disabled]}>
            {sendingImage ? <ActivityIndicator size="small" color={colors.ivory} /> : <Send size={19} color={colors.ivory} strokeWidth={1.8} />}
          </Pressable>
        </View>
        <View style={styles.actionRow}>
          {voice.state === "recording" ? (
            <>
              <Pressable accessibilityRole="button" accessibilityLabel="Gửi bản ghi âm" onPress={() => void voice.stopAndSendRecording()} style={styles.recordingSendButton}><Send size={18} color={colors.ivory} strokeWidth={1.8} /><Text style={styles.recordingSendText}>Gửi ghi âm</Text></Pressable>
              <Pressable accessibilityRole="button" accessibilityLabel="Hủy" onPress={voice.stopAll} style={styles.stopButton}><Text style={styles.stopText}>Hủy</Text></Pressable>
            </>
          ) : (
            <>
              {!busy && <Pressable accessibilityRole="button" accessibilityLabel="Bắt đầu nói với stylist" onPress={() => void voice.startRecording()} style={styles.micButton}><Mic size={24} color={colors.ivory} strokeWidth={1.8} /></Pressable>}
              {busy && <Pressable accessibilityRole="button" accessibilityLabel="Dừng" onPress={voice.stopAll} style={styles.stopButton}><Square size={16} color={colors.charcoal} fill={colors.charcoal} /><Text style={styles.stopText}>Dừng</Text></Pressable>}
            </>
          )}
          {Platform.OS === "web" && <Pressable accessibilityRole="button" onPress={voice.startSpeechFallback} style={styles.speechButton}><Text style={styles.speechText}>Nhận diện bằng trình duyệt</Text></Pressable>}
        </View>
        {Platform.OS !== "web" && (voice.state === "idle" || voice.state === "recording" || voice.state === "error") && <Text style={styles.nativeNote}>{voice.state === "recording" ? "Đang thu âm — chạm Gửi ghi âm để gửi, hoặc Hủy để bỏ." : "Chạm micro để nói, hoặc nhập câu hỏi ở trên."}</Text>}
      </View>
    </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background },
  editions: { flexDirection: "row", justifyContent: "center", gap: spacing.sm, paddingVertical: spacing.sm },
  edition: { minHeight: 34, paddingHorizontal: spacing.md, borderRadius: radii.pill, borderWidth: 1, borderColor: colors.border, justifyContent: "center" },
  editionActive: { backgroundColor: colors.charcoal, borderColor: colors.charcoal },
  editionText: { color: colors.textSecondary, fontFamily: fontFamilies.sansMedium, fontSize: 12 },
  editionTextActive: { color: colors.ivory },
  notice: { marginHorizontal: spacing.md, marginBottom: spacing.sm, padding: spacing.md, backgroundColor: colors.surface, borderLeftWidth: 3, borderLeftColor: colors.blush, gap: 4 },
  noticeTitle: { color: colors.textPrimary, fontFamily: fontFamilies.sansSemiBold, fontSize: 13 },
  conversation: { flex: 1 },
  conversationContent: { padding: spacing.md, gap: spacing.md, flexGrow: 1 },
  centerState: { flex: 1, alignItems: "center", justifyContent: "center", padding: spacing.xl, gap: spacing.md },
  greeting: { flex: 1, alignItems: "center", justifyContent: "center", paddingHorizontal: spacing.sm, gap: spacing.sm },
  greetingIcon: { width: 48, height: 48, borderRadius: radii.pill, backgroundColor: colors.surface, alignItems: "center", justifyContent: "center", marginBottom: spacing.xs },
  heading: { color: colors.textPrimary, fontFamily: fontFamilies.displayBold, fontSize: 19, textAlign: "center" },
  bodyText: { color: colors.textSecondary, fontFamily: fontFamilies.sansRegular, fontSize: 13, lineHeight: 19 },
  suggestions: { width: "100%", gap: spacing.sm, marginTop: spacing.md },
  suggestion: { borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface, borderRadius: radii.lg, padding: spacing.md },
  suggestionText: { color: colors.textPrimary, fontFamily: fontFamilies.sansMedium, fontSize: 13 },
  message: { maxWidth: "92%", padding: spacing.md, borderRadius: radii.lg, gap: 5 },
  userMessage: { alignSelf: "flex-end", backgroundColor: colors.charcoal, borderBottomRightRadius: radii.sm },
  assistantMessage: { alignSelf: "flex-start", backgroundColor: colors.surface, borderBottomLeftRadius: radii.sm },
  productList: { gap: spacing.xs, marginTop: spacing.sm },
  productCard: { minHeight: 86, flexDirection: "row", alignItems: "center", gap: spacing.sm, padding: spacing.xs, borderWidth: 1, borderColor: colors.border, borderRadius: radii.md, backgroundColor: colors.background },
  productImage: { width: 56, height: 70, borderRadius: radii.sm, backgroundColor: colors.greige },
  productInfo: { flex: 1, gap: 2 },
  productName: { color: colors.charcoal, fontFamily: fontFamilies.sansMedium, fontSize: 12, lineHeight: 16 },
  productPrice: { color: colors.mocha, fontFamily: fontFamilies.sansSemiBold, fontSize: 12 },
  productMeta: { color: colors.textSecondary, fontFamily: fontFamilies.sansRegular, fontSize: 10 },
  productLink: { minHeight: 44, textAlignVertical: "center", paddingHorizontal: spacing.xs, color: colors.mocha, fontFamily: fontFamilies.sansSemiBold, fontSize: 11 },
  editorialCard: { width: "100%", marginTop: spacing.sm, padding: spacing.md, borderWidth: 1, borderColor: colors.border, borderRadius: radii.sm, backgroundColor: colors.ivory, gap: 4 },
  cardLabelRow: { flexDirection: "row", alignItems: "center", gap: 6 },
  cardLabel: { color: colors.mocha, fontFamily: fontFamilies.sansSemiBold, fontSize: 10, letterSpacing: 1.6, textTransform: "uppercase" },
  cardTitle: { color: colors.charcoal, fontFamily: fontFamilies.displayBold, fontSize: 19, lineHeight: 25, fontStyle: "italic" },
  cardReason: { color: colors.mocha, fontFamily: fontFamilies.sansRegular, fontSize: 13, lineHeight: 19 },
  outfitList: { marginTop: spacing.sm, borderTopWidth: 1, borderTopColor: colors.border },
  outfitRow: { flexDirection: "row", gap: spacing.sm, paddingVertical: spacing.sm, borderBottomWidth: 1, borderBottomColor: colors.border },
  outfitThumb: { width: 64, height: 80, borderRadius: radii.sm, overflow: "hidden", backgroundColor: colors.cream },
  outfitImage: { width: "100%", height: "100%" },
  outfitInfo: { flex: 1, gap: 4 },
  outfitHeader: { flexDirection: "row", alignItems: "flex-start", gap: spacing.sm },
  outfitName: { color: colors.charcoal, fontFamily: fontFamilies.sansMedium, fontSize: 13, lineHeight: 18 },
  outfitPrice: { color: colors.charcoal, fontFamily: fontFamilies.sansSemiBold, fontSize: 13 },
  outfitColorRow: { flexDirection: "row", alignItems: "center", gap: 6 },
  colorDot: { width: 10, height: 10, borderRadius: radii.pill, borderWidth: 1, borderColor: colors.border },
  outfitMeta: { color: colors.mocha, fontFamily: fontFamilies.sansRegular, fontSize: 11 },
  sizeRow: { flexDirection: "row", flexWrap: "wrap", gap: 6, marginTop: 4 },
  sizePill: { minHeight: 36, minWidth: 36, paddingHorizontal: spacing.sm, borderRadius: radii.pill, borderWidth: 1, borderColor: colors.border, alignItems: "center", justifyContent: "center" },
  sizePillSelected: { backgroundColor: colors.charcoal, borderColor: colors.charcoal },
  sizePillUnavailable: { opacity: 0.45 },
  sizePillText: { color: colors.charcoal, fontFamily: fontFamilies.sansSemiBold, fontSize: 11 },
  sizePillTextSelected: { color: colors.ivory },
  sizePillTextUnavailable: { textDecorationLine: "line-through" },
  cardDivider: { height: 1, backgroundColor: colors.border, marginTop: 4 },
  totalRow: { flexDirection: "row", alignItems: "center", justifyContent: "space-between", paddingTop: spacing.sm },
  totalLabel: { color: colors.mocha, fontFamily: fontFamilies.sansSemiBold, fontSize: 10, letterSpacing: 1.4, textTransform: "uppercase" },
  totalValue: { color: colors.charcoal, fontFamily: fontFamilies.sansSemiBold, fontSize: 16 },
  stockWarning: { color: colors.error, fontFamily: fontFamilies.sansRegular, fontSize: 12, lineHeight: 17 },
  compareList: { marginTop: spacing.sm, borderTopWidth: 1, borderTopColor: colors.border },
  compareRow: { paddingVertical: spacing.sm, gap: 6, borderBottomWidth: 1, borderBottomColor: colors.border },
  compareHeader: { flexDirection: "row", gap: spacing.sm },
  compareImage: { width: 48, height: 64, borderRadius: radii.sm, backgroundColor: colors.cream },
  comparePrice: { color: colors.charcoal, fontFamily: fontFamilies.sansSemiBold, fontSize: 13 },
  compareMetaRow: { flexDirection: "row", alignItems: "center", flexWrap: "wrap", gap: 6 },
  compareHighlight: { color: colors.mocha, fontFamily: fontFamilies.sansRegular, fontSize: 12, lineHeight: 18 },
  compareLink: { minHeight: 44, justifyContent: "center", alignSelf: "flex-start" },
  compareLinkText: { color: colors.charcoal, fontFamily: fontFamilies.sansSemiBold, fontSize: 12, textDecorationLine: "underline" },
  actionBanner: { padding: spacing.sm, gap: spacing.xs, backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border, borderRadius: radii.md },
  feedbackError: { borderColor: colors.error },
  actionText: { color: colors.charcoal, fontFamily: fontFamilies.sansMedium, fontSize: 12 },
  bannerActions: { flexDirection: "row", flexWrap: "wrap", gap: spacing.xs },
  bannerButton: { minHeight: 44, justifyContent: "center", paddingHorizontal: spacing.sm, borderRadius: radii.pill, backgroundColor: colors.ivory },
  bannerButtonText: { color: colors.mocha, fontFamily: fontFamilies.sansSemiBold, fontSize: 11 },
  messageLabel: { color: colors.mocha, fontFamily: fontFamilies.sansSemiBold, fontSize: 9, letterSpacing: 1.1 },
  userMessageLabel: { color: colors.blush },
  messageText: { color: colors.textPrimary, fontFamily: fontFamilies.sansRegular, fontSize: 14, lineHeight: 21 },
  userMessageText: { color: colors.ivory },
  provider: { color: colors.textSecondary, fontFamily: fontFamilies.sansRegular, fontSize: 10, marginTop: 2 },
  userProvider: { color: colors.greige },
  liveStatus: { flexDirection: "row", alignItems: "center", gap: spacing.sm },
  errorBox: { padding: spacing.sm, backgroundColor: colors.surface, borderRadius: radii.md },
  errorText: { color: colors.error, fontFamily: fontFamilies.sansRegular, fontSize: 12 },
  retry: { minHeight: 44, paddingHorizontal: spacing.lg, justifyContent: "center", backgroundColor: colors.charcoal, borderRadius: radii.pill },
  retryText: { color: colors.ivory, fontFamily: fontFamilies.sansSemiBold, fontSize: 13 },
  controls: { paddingHorizontal: spacing.md, paddingTop: spacing.sm, paddingBottom: spacing.md, borderTopWidth: 1, borderColor: colors.border, gap: spacing.sm, backgroundColor: colors.background },
  imageChip: { flexDirection: "row", alignItems: "center", gap: spacing.sm, padding: spacing.xs, borderWidth: 1, borderColor: colors.border, borderRadius: radii.md, backgroundColor: colors.surface },
  imagePreview: { width: 44, height: 44, borderRadius: radii.sm, backgroundColor: colors.greige },
  imageName: { color: colors.charcoal, fontFamily: fontFamilies.sansMedium, fontSize: 12 },
  imageMeta: { color: colors.mocha, fontFamily: fontFamilies.sansRegular, fontSize: 10 },
  imageRemove: { width: 40, height: 40, borderRadius: radii.pill, alignItems: "center", justifyContent: "center", backgroundColor: colors.ivory },
  inputRow: { flexDirection: "row", alignItems: "center", gap: spacing.xs },
  attachButton: { width: 40, height: 44, borderRadius: radii.pill, alignItems: "center", justifyContent: "center", backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border },
  input: { flex: 1, minHeight: 46, borderWidth: 1, borderColor: colors.border, borderRadius: radii.pill, paddingHorizontal: spacing.md, color: colors.textPrimary, fontFamily: fontFamilies.sansRegular, fontSize: 14, backgroundColor: colors.surface },
  sendButton: { width: 46, height: 46, borderRadius: radii.pill, backgroundColor: colors.charcoal, alignItems: "center", justifyContent: "center" },
  disabled: { opacity: 0.45 },
  actionRow: { minHeight: 56, flexDirection: "row", alignItems: "center", justifyContent: "center", gap: spacing.md },
  micButton: { width: 60, height: 60, borderRadius: radii.pill, backgroundColor: colors.charcoal, alignItems: "center", justifyContent: "center" },
  micActive: { backgroundColor: colors.mocha },
  recordingSendButton: { minHeight: 48, flexDirection: "row", alignItems: "center", justifyContent: "center", gap: spacing.xs, paddingHorizontal: spacing.lg, borderRadius: radii.pill, backgroundColor: colors.mocha },
  recordingSendText: { color: colors.ivory, fontFamily: fontFamilies.sansSemiBold, fontSize: 13 },
  stopButton: { minHeight: 44, flexDirection: "row", alignItems: "center", gap: spacing.xs, paddingHorizontal: spacing.md, borderRadius: radii.pill, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface },
  stopText: { color: colors.textPrimary, fontFamily: fontFamilies.sansSemiBold, fontSize: 13 },
  speechButton: { minHeight: 44, justifyContent: "center", paddingHorizontal: spacing.sm },
  speechText: { color: colors.textSecondary, textDecorationLine: "underline", fontFamily: fontFamilies.sansMedium, fontSize: 11 },
  nativeNote: { color: colors.textSecondary, textAlign: "center", fontFamily: fontFamilies.sansRegular, fontSize: 10 },
});
