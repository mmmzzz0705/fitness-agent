package com.fitness.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 把前端 SSE 请求转发给 Python Agent 服务，并把 Python 的 SSE 事件原样透传给前端 */
@Service
public class AgentProxyService {

    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final String baseUrl;
    private final String token;
    private final ObjectMapper mapper;

    public AgentProxyService(@Value("${fitness.agent.base-url}") String baseUrl,
                             @Value("${fitness.internal.token}") String token,
                             ObjectMapper mapper) {
        this.baseUrl = baseUrl;
        this.token = token;
        this.mapper = mapper;
    }

    public SseEmitter chatStream(Map<String, Object> payload) {
        SseEmitter emitter = new SseEmitter(300_000L);
        HttpRequest req;
        try {
            req = HttpRequest.newBuilder(URI.create(baseUrl + "/chat"))
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream")
                    .header("X-Internal-Token", token)
                    .timeout(Duration.ofMinutes(5))
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                    .build();
        } catch (Exception e) {
            emitter.completeWithError(e);
            return emitter;
        }

        executor.submit(() -> {
            try {
                HttpResponse<InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
                if (resp.statusCode() != 200) {
                    String body = new String(resp.body().readAllBytes(), StandardCharsets.UTF_8);
                    sendError(emitter, "Agent 服务返回 " + resp.statusCode() + ": " + body);
                    emitter.complete();
                    return;
                }
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(resp.body(), StandardCharsets.UTF_8))) {
                    String line;
                    String event = "message";
                    StringBuilder data = new StringBuilder();
                    while ((line = reader.readLine()) != null) {
                        if (line.startsWith("event:")) {
                            event = line.substring(6).trim();
                        } else if (line.startsWith("data:")) {
                            if (data.length() > 0) {
                                data.append('\n');
                            }
                            data.append(line.substring(5).trim());
                        } else if (line.isEmpty()) {
                            if (data.length() > 0) {
                                emitter.send(SseEmitter.event().name(event).data(data.toString()));
                                data.setLength(0);
                            }
                            event = "message";
                        }
                    }
                    if (data.length() > 0) {
                        emitter.send(SseEmitter.event().name(event).data(data.toString()));
                    }
                }
                emitter.complete();
            } catch (Exception e) {
                sendError(emitter, "Agent 服务不可用: " + e.getMessage());
                emitter.complete();
            }
        });
        return emitter;
    }

    public Object get(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("X-Internal-Token", token)
                .timeout(Duration.ofSeconds(10))
                .GET().build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() != 200) {
            throw new IllegalStateException("agent " + resp.statusCode() + ": " + resp.body());
        }
        return mapper.readValue(resp.body(), Object.class);
    }

    public Object put(String path, Object body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("X-Internal-Token", token)
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(10))
                .PUT(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() != 200) {
            throw new IllegalStateException("agent " + resp.statusCode() + ": " + resp.body());
        }
        return mapper.readValue(resp.body(), Object.class);
    }

    public void delete(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("X-Internal-Token", token)
                .timeout(Duration.ofSeconds(10))
                .DELETE().build();
        http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private void sendError(SseEmitter emitter, String message) {
        try {
            emitter.send(SseEmitter.event().name("error")
                    .data(mapper.writeValueAsString(Map.of("message", message))));
        } catch (Exception ignored) {
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
