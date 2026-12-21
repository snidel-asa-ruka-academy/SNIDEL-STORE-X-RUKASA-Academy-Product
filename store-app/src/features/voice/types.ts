export type VoiceRole = "user" | "assistant";

export interface VoiceHistoryMessage {
  role: VoiceRole;
  content: string;
}

export interface VoiceMessage extends VoiceHistoryMessage {
  id: string;
  sttProvider?: string;
  createdAt: string;
}

export interface VoiceStatusResponse {
  enabled: boolean;
  sttConfigured: boolean;
  llmConfigured: boolean;
  ttsConfigured: boolean;
  providers: {
    sttPrimary: string | null;
    sttFallback: string | null;
    llm: string | null;
    tts: string | null;
  };
}

export type VoiceStylistState = "idle" | "recording" | "processing" | "speaking" | "error";

export interface VoiceTurnResult {
  audioBlob?: Blob;
  audioBytes?: Uint8Array;
  userText: string;
  replyText: string;
  sttProvider?: string;
}
