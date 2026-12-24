package com.dukaanai.backend.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** One manually delimited utterance. Only a final result can reach the command router. */
public final class SarvamRealtime implements WebSocket.Listener, AutoCloseable {
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private final ObjectMapper mapper;
    private final Consumer<String> partial;
    private final StringBuilder frame = new StringBuilder();
    private final CompletableFuture<WebSocket> ready = new CompletableFuture<>();
    private final CompletableFuture<String> result = new CompletableFuture<>();
    private volatile WebSocket socket;
    private volatile boolean ending;
    private volatile boolean closed;
    // Serialize sends, including chunks received during the TLS handshake.
    private CompletableFuture<WebSocket> tail;

    SarvamRealtime(ObjectMapper mapper, Consumer<String> partial) {
        this.mapper = mapper;
        this.partial = partial;
        tail = ready.orTimeout(6, TimeUnit.SECONDS)
                .thenCompose(ws -> ws.sendText("{\"event\":\"speech_start\"}", true));
        result.orTimeout(40, TimeUnit.SECONDS).exceptionally(error -> {
            close();
            return null;
        });
    }

    void connect(String key, String language, String terms) {
        URI endpoint = URI.create("wss://api.sarvam.ai/speech-to-text-realtime/ws?model=saaras:v4"
                + "&mode=" + SarvamAIService.SPEECH_MODE
                + "&stream_type=fast&encoding=linear16&sample_rate=16000&endpointing=manual"
                + "&language_code=" + SarvamAIService.locale(language)
                + "&keyterms=" + URLEncoder.encode(terms, StandardCharsets.UTF_8));
        HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(5))
                .header("API-SUBSCRIPTION-KEY", key)
                .buildAsync(endpoint, this).exceptionally(error -> {
                    close();
                    return null;
                });
    }

    @Override public void onOpen(WebSocket ws) {
        socket = ws;
        if (closed) ws.abort();
        else ws.request(1);
    }

    public void audio(byte[] chunk) {
        if (closed || ending || chunk.length == 0) return;
        for (int i = 0; i < chunk.length; i += 3200) {
            var bytes = ByteBuffer.wrap(chunk, i, Math.min(3200, chunk.length - i));
            tail = tail.thenCompose(ws -> ws.sendBinary(bytes, true));
        }
    }

    public String finish() {
        ending = true;
        tail.thenCompose(ws -> ws.sendText("{\"event\":\"speech_end\"}", true))
                .thenCompose(ws -> ws.sendText("{\"event\":\"end\"}", true))
                .exceptionally(error -> { close(); return null; });
        try {
            return result.get(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            return null;
        } finally {
            close();
        }
    }

    private String finalText;

    @Override public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
        try {
            frame.append(data);
            if (last && !closed) {
                var event = mapper.readTree(frame.toString());
                frame.setLength(0);
                String text = event.path("text").asText("").trim();
                switch (event.path("event").asText()) {
                    case "session.begin" -> ready.complete(ws);
                    case "transcript.partial" -> {
                        if (!ending && !text.isEmpty()) partial.accept(text);
                    }
                    case "transcript.final" -> {
                        if (!ending || finalText != null) close();
                        else finalText = text;
                    }
                    case "session.end" -> {
                        ws.sendClose(WebSocket.NORMAL_CLOSURE, "done");
                        result.complete(finalText);
                    }
                    case "error" -> close();
                }
            }
            if (!closed) ws.request(1);
        } catch (Exception e) {
            close();
        }
        return null;
    }

    @Override public void onError(WebSocket ws, Throwable error) { close(); }
    @Override public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
        close();
        return null;
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        ready.cancel(false);
        result.complete(null);
        if (socket != null && !socket.isOutputClosed()) socket.abort();
    }
}
