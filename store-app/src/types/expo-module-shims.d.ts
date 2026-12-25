// Temporary SDK 58 declarations for Expo packages missing from the current install.
// Remove this file after installing the dependencies restores their package-owned types.

declare module "expo-clipboard" {
  export function setStringAsync(text: string): Promise<boolean>;
}

declare module "expo-file-system" {
  export class Directory {
    readonly uri: string;
  }

  export const Paths: {
    readonly cache: Directory;
  };

  export class File {
    constructor(...paths: Array<string | Directory | File>);
    readonly uri: string;
    readonly name: string;
    readonly type: string;
    readonly exists: boolean;
    readonly size: number;
    write(content: string | ArrayBuffer | Uint8Array): Promise<void>;
    bytes(): Promise<Uint8Array<ArrayBuffer>>;
    delete(): void;
  }
}

declare module "expo-audio" {
  export interface RecordingOptions {
    directory?: "cache" | "document";
    fileName?: string;
    isMeteringEnabled?: boolean;
    extension: string;
    sampleRate: number;
    numberOfChannels: number;
    bitRate: number;
    android: Record<string, unknown>;
    ios: Record<string, unknown>;
    web: Record<string, unknown>;
  }

  export interface AudioStatus {
    didJustFinish: boolean;
    error: string | null;
  }

  export interface EventSubscription {
    remove(): void;
  }

  export class AudioRecorder {
    constructor(options: Partial<RecordingOptions>);
    readonly isRecording: boolean;
    readonly uri: string | null;
    prepareToRecordAsync(options?: Partial<RecordingOptions>): Promise<void>;
    record(): void;
    stop(): Promise<void>;
  }

  export class AudioPlayer {
    play(): void;
    pause(): void;
    remove(): void;
    addListener(
      event: "playbackStatusUpdate",
      listener: (status: AudioStatus) => void,
    ): EventSubscription;
  }

  export const AudioModule: {
    readonly AudioRecorder: typeof AudioRecorder;
    requestRecordingPermissionsAsync(): Promise<{ granted: boolean }>;
  };

  export const RecordingPresets: {
    readonly HIGH_QUALITY: RecordingOptions;
  };

  export function createAudioPlayer(source?: { uri?: string } | string | number | null): AudioPlayer;

  export function setAudioModeAsync(mode: {
    allowsRecording?: boolean;
    playsInSilentMode?: boolean;
  }): Promise<void>;
}
