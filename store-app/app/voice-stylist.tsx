import React, { useState } from "react";
import { ActivityIndicator, KeyboardAvoidingView, Platform, Pressable, ScrollView, StyleSheet, Text, TextInput, View } from "react-native";
import { Image } from "expo-image";
import { useRouter } from "expo-router";
import { SafeAreaView } from "react-native-safe-area-context";
import { Mic, Send, Square, Volume2 } from "lucide-react-native";
import { TopBar } from "@/components/ui/TopBar";
import { useVoiceStylist } from "@/features/voice";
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

export default function VoiceStylistScreen() {
  const router = useRouter();
  const profile = useAuthStore((s) => s.profile);
  const addCartItemMutation = useAddCartItemMutation();
  const addGuestItem = useGuestCartStore((s) => s.addItem);
  const [text, setText] = useState("");
  const [edition, setEdition] = useState<string | undefined>(undefined);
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

  const send = () => {
    const message = text.trim();
    if (!message) return;
    setText("");
    void voice.submitText(message);
  };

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
              </View>
            ))}
            {voice.pendingOpenAction && <View style={styles.actionBanner}><Text style={styles.actionText}>{`Sắp mở ${voice.pendingOpenAction.productName} sau khi đọc xong…`}</Text><View style={styles.bannerActions}><Pressable accessibilityRole="button" onPress={voice.confirmPendingActionNow} style={styles.bannerButton}><Text style={styles.bannerButtonText}>Mở ngay</Text></Pressable><Pressable accessibilityRole="button" onPress={voice.cancelPendingAction} style={styles.bannerButton}><Text style={styles.bannerButtonText}>Hủy</Text></Pressable></View></View>}
            {voice.actionFeedback && <View style={[styles.actionBanner, voice.actionFeedback.kind === "error" && styles.feedbackError]}><Text style={[styles.actionText, voice.actionFeedback.kind === "error" && styles.errorText]}>{voice.actionFeedback.text}</Text><View style={styles.bannerActions}>{voice.actionFeedback.canViewCart && <Pressable accessibilityRole="button" onPress={() => { voice.stopAll(); router.push("/(tabs)/cart"); }} style={styles.bannerButton}><Text style={styles.bannerButtonText}>Xem giỏ hàng</Text></Pressable>}{voice.actionFeedback.slug && <Pressable accessibilityRole="button" onPress={() => { voice.stopAll(); router.push({ pathname: "/product/[slug]", params: { slug: voice.actionFeedback!.slug! } }); }} style={styles.bannerButton}><Text style={styles.bannerButtonText}>Xem sản phẩm</Text></Pressable>}<Pressable accessibilityRole="button" onPress={voice.dismissActionFeedback} style={styles.bannerButton}><Text style={styles.bannerButtonText}>Đóng</Text></Pressable></View></View>}
            {statusLabel ? <View style={styles.liveStatus}><ActivityIndicator size="small" color={colors.mocha} /><Text style={styles.bodyText}>{statusLabel}</Text></View> : null}
            {voice.error ? <View style={styles.errorBox}><Text style={styles.errorText}>{voice.error}</Text></View> : null}
          </ScrollView>
        </>
      )}

      <View style={styles.controls}>
        <View style={styles.inputRow}>
          <TextInput accessibilityLabel="Tin nhắn cho stylist" value={text} onChangeText={setText} onSubmitEditing={send} returnKeyType="send" placeholder="Nhập câu hỏi của bạn…" placeholderTextColor={colors.mocha} style={styles.input} />
          <Pressable accessibilityRole="button" accessibilityLabel="Gửi tin nhắn" disabled={!text.trim()} onPress={send} style={[styles.sendButton, !text.trim() && styles.disabled]}><Send size={19} color={colors.ivory} strokeWidth={1.8} /></Pressable>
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
  message: { maxWidth: "86%", padding: spacing.md, borderRadius: radii.lg, gap: 5 },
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
  inputRow: { flexDirection: "row", alignItems: "center", gap: spacing.sm },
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
