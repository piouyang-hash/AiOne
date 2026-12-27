package org.myfx.controls.aione.AiService.controller.test;

import org.myfx.controls.aione.AiService.test.QueueTestHooks;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 仅实验项目使用：控制队列消费者竞态窗口的测试钩子。
 */
@RestController
@RequestMapping("/test/queue-hooks")
public class QueueTestHookController {

    @GetMapping
    public Map<String, Object> get() {
        return QueueTestHooks.snapshot();
    }

    @PostMapping
    public Map<String, Object> set(@RequestBody Map<String, Object> body) {
        long exitDelay = body.get("exitDelayMs") == null ? 0 : Long.parseLong(String.valueOf(body.get("exitDelayMs")));
        long unlockDelay = body.get("unlockDelayMs") == null ? 0 : Long.parseLong(String.valueOf(body.get("unlockDelayMs")));
        QueueTestHooks.setDelays(exitDelay, unlockDelay);
        return QueueTestHooks.snapshot();
    }

    @PostMapping("/reset")
    public Map<String, Object> reset() {
        QueueTestHooks.setDelays(0, 0);
        return QueueTestHooks.snapshot();
    }
}