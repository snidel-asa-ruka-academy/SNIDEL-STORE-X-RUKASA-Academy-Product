package com.snidel.store.voice.client;

public interface SttProvider {

    String providerName();

    boolean isConfigured();

    String transcribe(byte[] audioBytes, String contentType);
}
