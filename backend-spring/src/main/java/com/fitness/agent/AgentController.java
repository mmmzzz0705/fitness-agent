package com.fitness.agent;

import com.fitness.common.Result;
import com.fitness.security.UserContext;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/agent")
public class AgentController {

    private final AgentProxyService proxy;

    public AgentController(AgentProxyService proxy) {
        this.proxy = proxy;
    }

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@RequestBody Map<String, Object> body) {
        Map<String, Object> payload = new HashMap<>(body);
        payload.put("user_id", UserContext.userId());
        payload.remove("userId");
        return proxy.chatStream(payload);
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
}
