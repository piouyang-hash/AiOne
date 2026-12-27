# 聊天全链路自动测试

脚本：`test_chat_fullchain.py`

只依赖 Python 标准库，不需要 `pip install`。

## 跑一次

```powershell
python C:\Users\Administrator\IdeaProjects\AiOneTest\autotest\test_chat_fullchain.py
```

脚本会自动完成：

1. 临时把 `llm.purposes.main` 改成 `mock` 并重启后端；
2. 用测试账号 `1001001@qq.com` 登录；
3. 建立 WebSocket（8094）并发送 `/ai/chat/send`；
4. 按毫秒记录每个 `AI_PUSH` 分片的到达时间、相邻间隔；
5. 校验：是否收到多个内容分片、是否存在时间间隔、是否正常收到结束帧、是否有错误帧；
6. 无论成功失败，最后都会恢复原来的模型配置并重启后端。

输出示例：

```text
================ 流式分片到达时间 ================
 1.    420.3ms  Δ=             CONTENT len= 14  （Mock AI 模拟回复）
 2.    434.7ms  Δ=    +14.5ms  CONTENT len= 26  你好，我是当前运行的本地假模型...
...
 6.    657.6ms  Δ=   +134.8ms  END     len=  0
```

退出码：`0` 通过，`1` 测试失败，`2` 测试异常。

如果后端当前已经是 mock，也可以不重启直接跑：

```powershell
python C:\Users\Administrator\IdeaProjects\AiOneTest\autotest\test_chat_fullchain.py --no-restart
```

---

# 总结型滑动窗口假 AI 自动测试

脚本：`test_summary_window.py`（配套只读查询辅助：`MysqlQuery.java`）

验证内容：连续发送 17 轮消息，验证两处机制：

1. 第 11 轮后生成首条摘要并写入 `ai_chat_session_system_prompt`，第 12、13 轮最终 Prompt 带入 `<聊天历史摘要>：...`；
2. 第 16 轮后生成第二条合并摘要：第 16 轮前把 mock 回复标记从 A 切成 B，检查总结调用是否收到 `已有历史摘要：...A` + `新增对话：`（第 6~10 轮），以及第 17 轮最终 Prompt 是否切换为最新摘要 B。

全程只使用 mock，不调用真实 DeepSeek。为避免只能看到摘要结果、看不到总结请求内容，`MockChatModel.call()` 增加了记录入参 Prompt 的 INFO 日志。

```powershell
$env:JAVA_HOME='C:\Users\Administrator\.jdks\openjdk-26.0.1'
python C:\Users\Administrator\IdeaProjects\AiOneTest\autotest\test_summary_window.py
```

注意：

- 会临时把 `llm.purposes.main` 改成 `mock`，并临时覆盖 `mock-ai-reply.txt`；
- `/ai/chat/send` 有 10 次/60 秒限流，脚本会在第 11 轮前等待约 60 秒并重连 WebSocket；
- 结束后恢复配置与 mock 回复文件，并停止后端；
- 结构化结果写入 `autotest/summary_window_test_result.json`，测试报告在 `AiService/中文说明文档/总结滑动窗口假AI测试报告.md`。