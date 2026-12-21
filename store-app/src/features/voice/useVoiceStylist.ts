import { useCallback, useEffect, useRef, useState } from "react";
import { Platform } from "react-native";
import { ApiError } from "@/types/problemDetail";
import type { VoiceHistoryMessage, VoiceMessage, VoiceStatusResponse, VoiceStylistState } from "./types";
import { getVoiceStatus, sendVoiceAudio, sendVoiceText, trimVoiceHistory } from "./voiceApi";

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

export function useVoiceStylist(editionCode?: string) {
  const [status, setStatus] = useState<VoiceStatusResponse | null>(null);
  const [loadingStatus, setLoadingStatus] = useState(true);
  const [statusError, setStatusError] = useState<string | null>(null);
  const [state, setState] = useState<VoiceStylistState>("idle");
  const [messages, setMessages] = useState<VoiceMessage[]>([]);
  const [error, setError] = useState<string | null>(null);
  const abortRef = useRef<AbortController | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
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

  const stopAll = useCallback(() => {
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

  useEffect(() => () => stopAll(), [stopAll]);

  const playTurn = useCallback(async (result: Awaited<ReturnType<typeof sendVoiceText>>) => {
    setMessages((current) => [
      ...current,
      { id: `${Date.now()}-user`, role: "user", content: result.userText, sttProvider: result.sttProvider, createdAt: new Date().toISOString() },
      { id: `${Date.now()}-assistant`, role: "assistant", content: result.replyText, createdAt: new Date().toISOString() },
    ]);
    if (Platform.OS !== "web" || result.audioBlob.size === 0) {
      setState("idle");
      if (Platform.OS !== "web") setError("Nội dung trả lời đã sẵn sàng. Phát âm thanh sẽ được bổ sung trong bản native build Slice 6.");
      return;
    }
    try {
      const url = URL.createObjectURL(result.audioBlob);
      objectUrlRef.current = url;
      const audio = new Audio(url);
      audioRef.current = audio;
      setState("speaking");
      audio.onended = () => { stopAll(); };
      audio.onerror = () => { stopAll(); setError("Không phát được phần trả lời âm thanh."); };
      await audio.play();
    } catch {
      stopAll();
      setError("Không phát được phần trả lời âm thanh. Bạn vẫn có thể đọc nội dung bên trên.");
    }
  }, [stopAll]);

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
      setError("Thu âm micro native sẽ được bổ sung ở bản native build Slice 6. Bạn vẫn có thể nhập tin nhắn.");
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

  return { status, loadingStatus, statusError, state, messages, error, setError, loadStatus, startRecording, startSpeechFallback, submitText, stopAll };
}
