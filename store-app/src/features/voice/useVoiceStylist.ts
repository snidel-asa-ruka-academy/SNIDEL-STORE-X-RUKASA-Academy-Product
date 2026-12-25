import { useCallback, useEffect, useRef, useState } from "react";
import { Platform } from "react-native";
import { useRouter } from "expo-router";
import * as ImagePicker from "expo-image-picker";
import { AudioModule, createAudioPlayer, RecordingPresets, setAudioModeAsync, type AudioPlayer, type AudioRecorder } from "expo-audio";
import { File, Paths } from "expo-file-system";
import { ApiError } from "@/types/problemDetail";
import { formatVnd } from "@/lib/format";
import { useFilterStore, type CatalogSortOption } from "@/features/catalog";
import type {
  VoiceActionFeedback,
  VoiceAddToCartAction,
  VoiceFilterCatalogAction,
  VoiceHistoryMessage,
  VoiceImageSource,
  VoiceMessage,
  VoiceOpenProductAction,
  VoiceOutfitCard,
  VoiceOutfitCartResult,
  VoiceStatusResponse,
  VoiceStylistState,
  VoiceTurnResult,
} from "./types";
import {
  getVoiceStatus,
  sendVoiceAudio,
  sendVoiceAudioFile,
  sendVoiceImageStylist,
  sendVoiceText,
  trimVoiceHistory,
  validateVoiceImage,
  type VoiceImageUpload,
} from "./voiceApi";

interface SpeechRecognitionResultLike { [index: number]: { transcript: string }; }
interface SpeechRecognitionEventLike { results: ArrayLike<SpeechRecognitionResultLike>; }
interface SpeechRecognitionLike {
  lang: string;
  continuous: boolean;
  interimResults: boolean;
  onresult: ((event: SpeechRecognitionEventLike) => void) | null;
  onerror: (() => void) | null;
  onend: (() => void) | null;
  start(): void;
  stop(): void;
}
interface SpeechWindow extends Window {
  SpeechRecognition?: new () => SpeechRecognitionLike;
  webkitSpeechRecognition?: new () => SpeechRecognitionLike;
}

export interface UseVoiceStylistOptions { onOpenProduct?: (slug: string) => void; onAddToCart?: (action: VoiceAddToCartAction) => Promise<{ ok: boolean; message: string }>; }
export interface VoicePickedImage extends VoiceImageUpload { previewUri: string; size: number; }
const normalizeSort = (raw?: string | null): CatalogSortOption | undefined => {
  const value = raw?.trim().toLowerCase();
  if (!value) return undefined;
  if (["baseprice,asc", "base_price,asc", "price,asc", "price-asc", "price_asc"].includes(value)) return "price,asc";
  if (["baseprice,desc", "base_price,desc", "price,desc", "price-desc", "price_desc"].includes(value)) return "price,desc";
  if (["createdat,desc", "created_at,desc", "newest"].includes(value)) return "createdAt,desc";
  return undefined;
};
const filterCatalogFeedback = (action: VoiceFilterCatalogAction): string => {
  const parts: string[] = [];
  if (action.editionCode === "1023") parts.push("bộ sưu tập 1023 · MY SELECT");
  if (action.editionCode === "1201") parts.push("bộ sưu tập 1201 · HOLIDAY");
  if (action.categorySlug) parts.push(`danh mục ${action.categorySlug}`);
  if (typeof action.maxPrice === "number") parts.push(`giá tối đa ${formatVnd(action.maxPrice)}`);
  const sort = normalizeSort(action.sort);
  if (sort === "price,asc") parts.push("giá tăng dần");
  if (sort === "price,desc") parts.push("giá giảm dần");
  if (sort === "createdAt,desc") parts.push("mới nhất");
  if (action.searchQuery) parts.push(`từ khóa “${action.searchQuery}”`);
  return parts.length ? `Mình đã mở tìm kiếm với bộ lọc phù hợp: ${parts.join(", ")}.` : "Mình đã mở trang tìm kiếm để bạn xem thêm các gợi ý nhé.";
};
const inferImageType = (asset: ImagePicker.ImagePickerAsset): string => {
  const declared = (asset.mimeType ?? asset.file?.type ?? "").trim().toLowerCase();
  if (declared) return declared === "image/jpg" ? "image/jpeg" : declared;
  const name = (asset.fileName ?? asset.uri).toLowerCase();
  if (name.endsWith(".png")) return "image/png";
  if (name.endsWith(".webp")) return "image/webp";
  return "image/jpeg";
};
export function useVoiceStylist(editionCode?: string, options?: UseVoiceStylistOptions) {
  const router = useRouter();
  const [status, setStatus] = useState<VoiceStatusResponse | null>(null);
  const [loadingStatus, setLoadingStatus] = useState(true);
  const [statusError, setStatusError] = useState<string | null>(null);
  const [state, setState] = useState<VoiceStylistState>("idle");
  const [messages, setMessages] = useState<VoiceMessage[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [pendingOpenAction, setPendingOpenAction] = useState<VoiceOpenProductAction | null>(null);
  const pendingOpenActionRef = useRef<VoiceOpenProductAction | null>(null);
  const openTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const [actionFeedback, setActionFeedback] = useState<VoiceActionFeedback | null>(null);
  const onOpenProductRef = useRef(options?.onOpenProduct);
  const onAddToCartRef = useRef(options?.onAddToCart);
  onOpenProductRef.current = options?.onOpenProduct;
  onAddToCartRef.current = options?.onAddToCart;
  const abortRef = useRef<AbortController | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const nativeRecorderRef = useRef<AudioRecorder | null>(null);
  const nativePlayerRef = useRef<AudioPlayer | null>(null);
  const nativePlayerSubscriptionRef = useRef<{ remove(): void } | null>(null);
  const nativeAudioFileRef = useRef<File | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const contextRef = useRef<AudioContext | null>(null);
  const sourceRef = useRef<MediaStreamAudioSourceNode | null>(null);
  const analyserRef = useRef<AnalyserNode | null>(null);
  const animationRef = useRef<number | null>(null);
  const silenceRef = useRef<number | null>(null);
  const speechRef = useRef<SpeechRecognitionLike | null>(null);
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const objectUrlRef = useRef<string | null>(null);
  const chunksRef = useRef<BlobPart[]>([]);
  const startedSpeakingRef = useRef(false);

  const loadStatus = useCallback(async () => {
    setLoadingStatus(true);
    setStatusError(null);
    try {
      setStatus(await getVoiceStatus());
    } catch (caught) {
      setStatusError(caught instanceof Error ? caught.message : "Không lấy được trạng thái dịch vụ.");
    } finally {
      setLoadingStatus(false);
    }
  }, []);

  useEffect(() => { void loadStatus(); }, [loadStatus]);

  const cleanupMedia = useCallback(() => {
    abortRef.current?.abort();
    abortRef.current = null;
    if (audioRef.current) {
      const activeAudio = audioRef.current;
      audioRef.current = null;
      activeAudio.onended = null;
      activeAudio.onerror = null;
      activeAudio.pause();
      activeAudio.removeAttribute("src");
      activeAudio.load();
    }
    if (objectUrlRef.current) {
      URL.revokeObjectURL(objectUrlRef.current);
      objectUrlRef.current = null;
    }
    nativePlayerSubscriptionRef.current?.remove();
    nativePlayerSubscriptionRef.current = null;
    const nativePlayer = nativePlayerRef.current;
    nativePlayerRef.current = null;
    if (nativePlayer) { nativePlayer.pause(); nativePlayer.remove(); }
    const nativeAudioFile = nativeAudioFileRef.current;
    nativeAudioFileRef.current = null;
    if (nativeAudioFile) { try { if (nativeAudioFile.exists) nativeAudioFile.delete(); } catch { /* Cache cleanup is best effort. */ } }
    const nativeRecorder = nativeRecorderRef.current;
    nativeRecorderRef.current = null;
    if (nativeRecorder?.isRecording) void nativeRecorder.stop().catch(() => undefined);
    if (recorderRef.current && recorderRef.current.state !== "inactive") {
      recorderRef.current.onstop = null;
      recorderRef.current.stop();
    }
    recorderRef.current = null;
    speechRef.current?.stop();
    speechRef.current = null;
    if (animationRef.current !== null) cancelAnimationFrame(animationRef.current);
    animationRef.current = null;
    if (silenceRef.current !== null) clearTimeout(silenceRef.current);
    silenceRef.current = null;
    sourceRef.current?.disconnect();
    sourceRef.current = null;
    analyserRef.current = null;
    streamRef.current?.getTracks().forEach((track) => track.stop());
    streamRef.current = null;
    const context = contextRef.current;
    contextRef.current = null;
    if (context && context.state !== "closed") void context.close().catch(() => undefined);
    setState((current) => current === "idle" ? current : "idle");
  }, []);

  const cancelPendingAction = useCallback(() => { if (openTimerRef.current) clearTimeout(openTimerRef.current); openTimerRef.current = null; pendingOpenActionRef.current = null; setPendingOpenAction(null); }, []);
  const stopAll = useCallback(() => { cleanupMedia(); cancelPendingAction(); }, [cleanupMedia, cancelPendingAction]);
  const confirmPendingActionNow = useCallback(() => { const action = pendingOpenActionRef.current; stopAll(); if (action) onOpenProductRef.current?.(action.slug); }, [stopAll]);
  const dismissActionFeedback = useCallback(() => setActionFeedback(null), []);
  useEffect(() => () => stopAll(), [stopAll]);

  const playTurn = useCallback(async (result: VoiceTurnResult) => {
    setActionFeedback(null);
    cancelPendingAction();
    setMessages((current) => [
      ...current,
      { id: `${Date.now()}-user`, role: "user", content: result.userText, sttProvider: result.sttProvider, createdAt: new Date().toISOString() },
      { id: `${Date.now()}-assistant`, role: "assistant", content: result.replyText, products: result.products, action: result.action, outfit: result.outfit, comparison: result.comparison, createdAt: new Date().toISOString() },
    ]);
    if (result.action?.type === "ADD_TO_CART" && onAddToCartRef.current) { const action = result.action; void onAddToCartRef.current(action).then((res) => setActionFeedback({ kind: res.ok ? "success" : "error", text: res.message, slug: action.slug, canViewCart: res.ok })).catch(() => setActionFeedback({ kind: "error", text: "Không thể thêm vào giỏ hàng.", slug: action.slug })); }
    if (result.action?.type === "FILTER_CATALOG") {
      const filterAction = result.action;
      const edition = filterAction.editionCode === "1023" || filterAction.editionCode === "1201" ? filterAction.editionCode : undefined;
      const sort = normalizeSort(filterAction.sort);
      useFilterStore.getState().setFilter({
        q: filterAction.searchQuery ?? "",
        categorySlug: filterAction.categorySlug ?? undefined,
        editionCode: edition,
        editLabel: undefined,
        minPrice: undefined,
        maxPrice: typeof filterAction.maxPrice === "number" ? filterAction.maxPrice : undefined,
        ...(sort ? { sort } : {}),
      });
      setActionFeedback({ kind: "success", text: filterCatalogFeedback(filterAction) });
      router.push("/search");
    }
    if (result.action?.type === "OPEN_PRODUCT") { pendingOpenActionRef.current = result.action; setPendingOpenAction(result.action); }
    const completePlaybackAndTriggerPendingOpen = () => { cleanupMedia(); const pending = pendingOpenActionRef.current; cancelPendingAction(); if (pending) onOpenProductRef.current?.(pending.slug); };
    const scheduleFallbackOpen = () => { if (openTimerRef.current) clearTimeout(openTimerRef.current); openTimerRef.current = setTimeout(() => { const pending = pendingOpenActionRef.current; pendingOpenActionRef.current = null; openTimerRef.current = null; setPendingOpenAction(null); if (pending) onOpenProductRef.current?.(pending.slug); }, 1500); };
    if (Platform.OS !== "web") {
      if (!result.audioBytes?.length) { setState("idle"); if (result.action?.type === "OPEN_PRODUCT") scheduleFallbackOpen(); return; }
      try {
        await setAudioModeAsync({ allowsRecording: false, playsInSilentMode: true });
        const file = new File(Paths.cache, `voice-reply-${Date.now()}.mp3`);
        await file.write(result.audioBytes);
        nativeAudioFileRef.current = file;
        const player = createAudioPlayer({ uri: file.uri });
        nativePlayerRef.current = player;
        nativePlayerSubscriptionRef.current = player.addListener("playbackStatusUpdate", (playbackStatus) => {
          if ("error" in playbackStatus && typeof playbackStatus.error === "string" && playbackStatus.error) {
            cleanupMedia();
            setError("Không phát được phần trả lời âm thanh. Bạn vẫn có thể đọc nội dung bên trên.");
            scheduleFallbackOpen();
            return;
          }
          if (playbackStatus.didJustFinish) completePlaybackAndTriggerPendingOpen();
        });
        setState("speaking");
        player.play();
      } catch (caught) {
        if (__DEV__) console.warn("[voice] native playback error:", caught);
        cleanupMedia();
        setError("Không phát được phần trả lời âm thanh. Bạn vẫn có thể đọc nội dung bên trên.");
        scheduleFallbackOpen();
      }
      return;
    }
    if (!result.audioBlob || result.audioBlob.size === 0) {
      setState("idle");
      if (result.action?.type === "OPEN_PRODUCT") scheduleFallbackOpen();
      return;
    }
    try {
      const url = URL.createObjectURL(result.audioBlob);
      objectUrlRef.current = url;
      const audio = new Audio(url);
      audioRef.current = audio;
      setState("speaking");
      audio.onended = () => { completePlaybackAndTriggerPendingOpen(); };
      audio.onerror = () => { cleanupMedia(); setError("Không phát được phần trả lời âm thanh."); scheduleFallbackOpen(); };
      await audio.play();
    } catch {
      cleanupMedia();
      setError("Không phát được phần trả lời âm thanh. Bạn vẫn có thể đọc nội dung bên trên.");
      scheduleFallbackOpen();
    }
  }, [cancelPendingAction, cleanupMedia]);

  const submitText = useCallback(async (text: string) => {
    const cleanText = text.trim();
    if (!cleanText) return;
    stopAll();
    setError(null);
    setState("processing");
    const controller = new AbortController();
    abortRef.current = controller;
    const history = trimVoiceHistory(messages).map(({ role, content }): VoiceHistoryMessage => ({ role, content }));
    try {
      await playTurn(await sendVoiceText({ text: cleanText, history, editionCode, signal: controller.signal }));
    } catch (caught) {
      if (controller.signal.aborted) return;
      setState("error");
      setError(caught instanceof Error ? caught.message : "Không gửi được tin nhắn.");
    } finally {
      if (abortRef.current === controller) abortRef.current = null;
    }
  }, [editionCode, messages, playTurn, stopAll]);

  const pickImage = useCallback(async (source: VoiceImageSource): Promise<VoicePickedImage | null> => {
    setError(null);
    try {
      if (Platform.OS !== "web") {
        const permission = source === "camera"
          ? await ImagePicker.requestCameraPermissionsAsync()
          : await ImagePicker.requestMediaLibraryPermissionsAsync();
        if (!permission.granted) {
          setError(source === "camera" ? "Bạn cần cho phép truy cập camera để chụp ảnh." : "Bạn cần cho phép truy cập thư viện ảnh để chọn ảnh.");
          return null;
        }
      }
      const result = source === "camera"
        ? await ImagePicker.launchCameraAsync({ mediaTypes: ["images"], quality: 0.85, allowsEditing: false })
        : await ImagePicker.launchImageLibraryAsync({ mediaTypes: ["images"], quality: 0.85, allowsMultipleSelection: false });
      if (result.canceled) return null;
      const asset = result.assets[0];
      if (!asset) { setError("Ảnh không hợp lệ hoặc rỗng. Vui lòng chọn ảnh khác."); return null; }
      const mimeType = inferImageType(asset);
      let size = asset.file?.size ?? asset.fileSize;
      if (size === undefined && Platform.OS !== "web") {
        try { const nativeFile = new File(asset.uri); if (nativeFile.exists && nativeFile.size !== null) size = nativeFile.size; } catch { /* Fall back to server-side validation. */ }
      }
      const picked: VoicePickedImage = { uri: asset.uri, previewUri: asset.uri, fileName: asset.fileName ?? undefined, mimeType, size: size ?? 0, file: asset.file };
      const validationError = validateVoiceImage(picked);
      if (validationError) { setError(validationError); return null; }
      return picked;
    } catch {
      setError("Không thể mở thư viện ảnh. Vui lòng thử lại.");
      return null;
    }
  }, []);

  const sendImage = useCallback(async (image: VoicePickedImage, question?: string): Promise<boolean> => {
    const validationError = validateVoiceImage(image);
    if (validationError) { setError(validationError); return false; }
    stopAll();
    setError(null);
    setState("processing");
    const controller = new AbortController();
    abortRef.current = controller;
    try {
      const result = await sendVoiceImageStylist({ image, question, editionCode, signal: controller.signal });
      await playTurn({ ...result, userText: result.userText || question?.trim() || "Ảnh bạn vừa gửi" });
      return true;
    } catch (caught) {
      if (controller.signal.aborted) return false;
      setState("error");
      setError(caught instanceof Error ? caught.message : "Không gửi được ảnh.");
      return false;
    } finally {
      if (abortRef.current === controller) abortRef.current = null;
    }
  }, [editionCode, playTurn, stopAll]);

  const addOutfitToCart = useCallback(async (outfit: VoiceOutfitCard, selectedVariantIds?: Record<number, number>): Promise<VoiceOutfitCartResult> => {
    const totalCount = outfit.items.length;
    const addedNames: string[] = [];
    const failures: string[] = [];
    for (const item of outfit.items) {
      const requestedId = selectedVariantIds?.[item.productId] ?? item.selectedVariantId;
      const variant = item.variants.find((candidate) => candidate.variantId === requestedId) ?? item.variants.find((candidate) => candidate.variantId === item.selectedVariantId) ?? item.variants[0];
      if (!variant) { failures.push(`${item.productName} chưa có biến thể phù hợp`); continue; }
      if (variant.stock <= 0) { failures.push(`${item.productName} (${variant.colorName} · ${variant.size}) đã hết hàng`); continue; }
      if (!onAddToCartRef.current) { failures.push(`${item.productName} (${variant.colorName} · ${variant.size})`); continue; }
      try {
        const result = await onAddToCartRef.current({
          type: "ADD_TO_CART",
          slug: item.slug,
          productId: item.productId,
          productName: item.productName,
          variantId: variant.variantId,
          sku: variant.sku,
          colorName: variant.colorName,
          colorHex: variant.colorHex ?? null,
          size: variant.size,
          imageUrl: item.imageUrl ?? null,
          unitPrice: variant.price,
          quantity: 1,
          availableStock: variant.stock,
        });
        if (result.ok) addedNames.push(item.productName);
        else failures.push(`${item.productName} (${variant.colorName} · ${variant.size})`);
      } catch {
        failures.push(`${item.productName} (${variant.colorName} · ${variant.size})`);
      }
    }
    const addedCount = addedNames.length;
    if (totalCount > 0 && addedCount === totalCount && failures.length === 0) {
      const message = `Đã thêm cả set "${outfit.title}" (${addedCount} món) vào giỏ hàng.`;
      setActionFeedback({ kind: "success", text: message, canViewCart: true });
      return { ok: true, addedCount, totalCount, message };
    }
    if (addedCount > 0) {
      const message = `Đã thêm ${addedCount}/${totalCount} món của set "${outfit.title}" vào giỏ hàng. Chưa thêm được: ${failures.join("; ")}.`;
      setActionFeedback({ kind: "error", text: message, canViewCart: true });
      return { ok: false, addedCount, totalCount, message };
    }
    const message = failures.length > 0 ? `Chưa thể thêm cả set vào giỏ: ${failures.join("; ")}.` : "Set này chưa có món nào để thêm vào giỏ.";
    setActionFeedback({ kind: "error", text: message });
    return { ok: false, addedCount, totalCount, message };
  }, []);

  const startSpeechFallback = useCallback(() => {
    if (Platform.OS !== "web" || typeof window === "undefined") return false;
    const speechWindow = window as SpeechWindow;
    const Recognition = speechWindow.SpeechRecognition ?? speechWindow.webkitSpeechRecognition;
    if (!Recognition) {
      setState("error");
      setError("Trình duyệt này chưa hỗ trợ nhận diện giọng nói. Bạn có thể nhập nội dung bên dưới.");
      return false;
    }
    const recognition = new Recognition();
    speechRef.current = recognition;
    recognition.lang = "vi-VN";
    recognition.continuous = false;
    recognition.interimResults = false;
    recognition.onresult = (event) => {
      const text = event.results[0]?.[0]?.transcript?.trim();
      speechRef.current = null;
      if (text) void submitText(text);
      else { setState("idle"); setError("Chưa nghe rõ nội dung. Bạn thử nói lại nhé."); }
    };
    recognition.onerror = () => { speechRef.current = null; setState("error"); setError("Không nhận diện được giọng nói. Bạn có thể nhập nội dung bên dưới."); };
    recognition.onend = () => { if (speechRef.current === recognition) { speechRef.current = null; setState("idle"); } };
    try { recognition.start(); setState("recording"); return true; }
    catch { setState("error"); setError("Không thể bật nhận diện giọng nói trong trình duyệt này."); return false; }
  }, [submitText]);

  const startRecording = useCallback(async () => {
    if (Platform.OS !== "web") {
      stopAll();
      setError(null);
      try {
        const permission = await AudioModule.requestRecordingPermissionsAsync();
        if (!permission.granted) { setState("error"); setError("Bạn cần cho phép truy cập micro để gửi câu hỏi bằng giọng nói."); return; }
        await setAudioModeAsync({ allowsRecording: true, playsInSilentMode: true });
        const platformPreset = {
          extension: RecordingPresets.HIGH_QUALITY.extension,
          sampleRate: RecordingPresets.HIGH_QUALITY.sampleRate,
          numberOfChannels: RecordingPresets.HIGH_QUALITY.numberOfChannels,
          bitRate: RecordingPresets.HIGH_QUALITY.bitRate,
          ...(Platform.OS === "android" ? RecordingPresets.HIGH_QUALITY.android : RecordingPresets.HIGH_QUALITY.ios),
        };
        const recorder = new AudioModule.AudioRecorder(platformPreset);
        nativeRecorderRef.current = recorder;
        await recorder.prepareToRecordAsync(RecordingPresets.HIGH_QUALITY);
        recorder.record();
        setState("recording");
      } catch {
        nativeRecorderRef.current = null;
        setState("error");
        setError("Không truy cập được micro. Hãy kiểm tra quyền micro hoặc nhập nội dung bên dưới.");
      }
      return;
    }
    stopAll();
    setError(null);
    if (typeof navigator === "undefined" || !navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === "undefined") {
      if (!startSpeechFallback()) setError("Trình duyệt không hỗ trợ thu âm. Bạn có thể nhập nội dung bên dưới.");
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      streamRef.current = stream;
      const preferred = "audio/webm;codecs=opus";
      const recorder = MediaRecorder.isTypeSupported(preferred)
        ? new MediaRecorder(stream, { mimeType: preferred })
        : new MediaRecorder(stream);
      recorderRef.current = recorder;
      chunksRef.current = [];
      recorder.ondataavailable = (event) => { if (event.data.size) chunksRef.current.push(event.data); };
      recorder.onstop = async () => {
        const blob = new Blob(chunksRef.current, { type: recorder.mimeType || "audio/webm" });
        stream.getTracks().forEach((track) => track.stop());
        if (streamRef.current === stream) streamRef.current = null;
        if (!blob.size) { setState("idle"); return; }
        setState("processing");
        const controller = new AbortController();
        abortRef.current = controller;
        const history = trimVoiceHistory(messages).map(({ role, content }): VoiceHistoryMessage => ({ role, content }));
        try {
          await playTurn(await sendVoiceAudio({ audioBlob: blob, history, editionCode, signal: controller.signal }));
        } catch (caught) {
          if (controller.signal.aborted) return;
          if (caught instanceof ApiError && caught.code === "STT_UNAVAILABLE") {
            if (startSpeechFallback()) return;
          }
          setState("error");
          setError(caught instanceof Error ? caught.message : "Không xử lý được bản ghi âm.");
        } finally {
          if (abortRef.current === controller) abortRef.current = null;
        }
      };
      recorder.start();
      setState("recording");
      startedSpeakingRef.current = false;
      try {
        const Context = window.AudioContext ?? (window as Window & { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
        if (Context) {
          const context = new Context();
          contextRef.current = context;
          const source = context.createMediaStreamSource(stream);
          const analyser = context.createAnalyser();
          analyser.fftSize = 1024;
          source.connect(analyser);
          sourceRef.current = source;
          analyserRef.current = analyser;
          const samples = new Uint8Array(analyser.fftSize);
          const sample = () => {
            if (recorderRef.current !== recorder || recorder.state === "inactive") return;
            analyser.getByteTimeDomainData(samples);
            let sum = 0;
            for (const value of samples) { const normalized = (value - 128) / 128; sum += normalized * normalized; }
            const rms = Math.sqrt(sum / samples.length);
            if (rms > 0.035) {
              startedSpeakingRef.current = true;
              if (silenceRef.current !== null) clearTimeout(silenceRef.current);
              silenceRef.current = null;
            } else if (startedSpeakingRef.current && silenceRef.current === null) {
              silenceRef.current = window.setTimeout(() => { if (recorder.state !== "inactive") recorder.stop(); }, 1400);
            }
            animationRef.current = requestAnimationFrame(sample);
          };
          animationRef.current = requestAnimationFrame(sample);
        }
      } catch {
        // Recording remains available when AudioContext is blocked; VAD is optional.
      }
    } catch {
      if (!startSpeechFallback()) {
        setState("error");
        setError("Không truy cập được micro. Hãy kiểm tra quyền micro hoặc nhập nội dung bên dưới.");
      }
    }
  }, [editionCode, messages, playTurn, startSpeechFallback, stopAll]);

  const stopAndSendRecording = useCallback(async () => {
    if (Platform.OS === "web") {
      const recorder = recorderRef.current;
      if (recorder && recorder.state !== "inactive") recorder.stop();
      return;
    }
    const recorder = nativeRecorderRef.current;
    if (!recorder) return;
    nativeRecorderRef.current = null;
    setState("processing");
    setError(null);
    const controller = new AbortController();
    abortRef.current = controller;
    const history = trimVoiceHistory(messages).map(({ role, content }): VoiceHistoryMessage => ({ role, content }));
    try {
      await recorder.stop();
      await setAudioModeAsync({ allowsRecording: false, playsInSilentMode: true });
      const recordingUri = recorder.uri;
      if (!recordingUri) throw new Error("Không đọc được tệp ghi âm.");
      const recordingFile = new File(recordingUri);
      try {
        if (!recordingFile.exists || recordingFile.size === 0) {
          throw new Error("Bản ghi âm quá ngắn. Bạn hãy nói rõ hơn một chút rồi gửi nhé.");
        }
        await playTurn(await sendVoiceAudioFile({ uri: recordingUri, history, editionCode, signal: controller.signal }));
      } finally {
        try { if (recordingFile.exists) recordingFile.delete(); } catch { /* Cache cleanup is best effort. */ }
      }
    } catch (caught) {
      if (!controller.signal.aborted) {
        setState("error");
        setError(caught instanceof Error ? caught.message : "Không xử lý được bản ghi âm.");
      }
    } finally {
      if (abortRef.current === controller) abortRef.current = null;
    }
  }, [editionCode, messages, playTurn]);

  return { status, loadingStatus, statusError, state, messages, error, setError, loadStatus, startRecording, stopAndSendRecording, startSpeechFallback, submitText, pickImage, sendImage, addOutfitToCart, stopAll, pendingOpenAction, actionFeedback, dismissActionFeedback, cancelPendingAction, confirmPendingActionNow };
}
