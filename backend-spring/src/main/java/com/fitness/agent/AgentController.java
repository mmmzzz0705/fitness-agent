package com.fitness.agent;

import com.fitness.common.BusinessException;
import com.fitness.common.Result;
import com.fitness.security.UserContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/v1/agent")
public class AgentController {

    private static final Pattern UUID_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    private static final int MAX_MESSAGE_LENGTH = 2000;
    private static final int CHAT_RATE_LIMIT_PER_MIN = 20;

    private final AgentProxyService proxy;
    private final StringRedisTemplate redis;

    public AgentController(AgentProxyService proxy, StringRedisTemplate redis) {
        this.proxy = proxy;
        this.redis = redis;
    }

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@RequestBody Map<String, Object> body) {
        Object message = body.get("message");
        if (!(message instanceof String text) || text.isBlank()) {
            throw new BusinessException(400, "消息不能为空");
        }
        if (text.length() > MAX_MESSAGE_LENGTH) {
            throw new BusinessException(400, "消息过长，请控制在 " + MAX_MESSAGE_LENGTH + " 字以内");
        }
        Object convId = body.get("conversationId");
        if (convId != null && !(convId instanceof Number)) {
            throw new BusinessException(400, "conversationId 不合法");
        }
        Long userId = UserContext.userId();
        checkChatRateLimit(userId);

        Map<String, Object> payload = new HashMap<>(body);
        payload.put("user_id", userId);
        payload.remove("userId");
        return proxy.chatStream(payload);
    }

    private void checkChatRateLimit(Long userId) {
        String key = "agent:chat:rate:" + userId;
        Long count;
        try {
            count = redis.opsForValue().increment(key);
            if (count != null && count == 1) {
                redis.expire(key, Duration.ofMinutes(1));
            }
        } catch (Exception e) {
            // Redis 不可用时降级为不限流，不阻断对话
            return;
        }
        if (count != null && count > CHAT_RATE_LIMIT_PER_MIN) {
            throw new BusinessException(429, "AI 教练请求过于频繁，请稍后再试");
        }
    }

    @GetMapping("/conversations")
    public Result<Object> conversations() throws Exception {
        return Result.ok(proxy.get("/conversations?user_id=" + UserContext.userId()));
    }

    @GetMapping("/conversations/{id}/messages")
    public Result<Object> messages(@PathVariable Long id) throws Exception {
        return Result.ok(proxy.get("/conversations/" + id + "/messages?user_id=" + UserContext.userId()));
    }

    @DeleteMapping("/conversations/{id}")
    public Result<Void> delete(@PathVariable Long id) throws Exception {
        proxy.delete("/conversations/" + id + "?user_id=" + UserContext.userId());
        return Result.ok();
    }

    @PutMapping("/conversations/{id}")
    public Result<Object> rename(@PathVariable Long id, @RequestBody Map<String, Object> body) throws Exception {
        Object title = body.get("title");
        if (title != null && (!(title instanceof String) || ((String) title).length() > 100)) {
            throw new BusinessException(400, "会话名称不能超过 100 字");
        }
        return Result.ok(proxy.put("/conversations/" + id + "?user_id=" + UserContext.userId(), body));
    }

    @GetMapping("/memories")
    public Result<Object> memories() throws Exception {
        return Result.ok(proxy.get("/memories?user_id=" + UserContext.userId()));
    }

    @DeleteMapping("/memories/fact/{id}")
    public Result<Void> deleteFact(@PathVariable Long id) throws Exception {
        proxy.delete("/memories/fact/" + id + "?user_id=" + UserContext.userId());
        return Result.ok();
    }

    @DeleteMapping("/memories/semantic/{id}")
    public Result<Void> deleteSemantic(@PathVariable String id) throws Exception {
        if (id == null || !UUID_PATTERN.matcher(id).matches()) {
            throw new BusinessException(400, "记忆标识不合法");
        }
        proxy.delete("/memories/semantic/" + id + "?user_id=" + UserContext.userId());
        return Result.ok();
    }

    @DeleteMapping("/memories")
    public Result<Void> clearMemories() throws Exception {
        proxy.delete("/memories?user_id=" + UserContext.userId());
        return Result.ok();
    }
}
