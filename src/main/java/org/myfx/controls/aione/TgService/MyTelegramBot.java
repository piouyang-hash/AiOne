package org.myfx.controls.aione.TgService;

import jakarta.annotation.Resource;
import org.myfx.controls.aione.TgService.entity.event.TelegramMessageReceivedEvent;
import org.myfx.controls.aione.TgService.entity.event.TelegramSendMsgEvent;
import org.myfx.controls.aione.TgService.service.TgUserChatRelService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.bots.DefaultBotOptions;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

@Component
public class MyTelegramBot extends TelegramLongPollingBot {

    private final String botToken;
    private final String botUsername;

    @Resource
    private TgUserChatRelService tgUserChatRelService;

    // 仅依赖事件发布器，无任何业务Service，彻底消除循环源头
    @Resource
    private ApplicationEventPublisher eventPublisher;

    public MyTelegramBot(
            @Value("${telegram.bot.token}") String botToken,
            @Value("${telegram.bot.username}") String botUsername,
            @Value("${telegram.bot.proxy.host:127.0.0.1}") String proxyHost,
            @Value("${telegram.bot.proxy.port:10808}") int proxyPort,
            @Value("${telegram.bot.proxy.type:SOCKS5}") String proxyType) {
        super(createProxyOptions(proxyHost, proxyPort, proxyType));
        this.botToken = botToken;
        this.botUsername = botUsername;
    }

    private static DefaultBotOptions createProxyOptions(String host, int port, String type) {
        DefaultBotOptions options = new DefaultBotOptions();
        options.setProxyHost(host);
        options.setProxyPort(port);
        if ("HTTP".equalsIgnoreCase(type)) {
            options.setProxyType(DefaultBotOptions.ProxyType.HTTP);
        } else {
            options.setProxyType(DefaultBotOptions.ProxyType.SOCKS5);
        }
        return options;
    }

    @Override
    public String getBotToken() {
        return this.botToken;
    }

    @Override
    public String getBotUsername() {
        return this.botUsername;
    }

    @Override
    public void onUpdateReceived(Update update) {
        if (update.hasMessage() && update.getMessage().hasText()) {
            String text = update.getMessage().getText().trim();
            long chatId = update.getMessage().getChatId();

            // 无论指令还是普通消息，先执行绑定（幂等，重复执行不影响）
            tgUserChatRelService.bindUserChat(chatId);

            // ==================== 指令处理 ====================
            if (text.startsWith("/")) {
                boolean isCommand = update.getMessage().getEntities() != null &&
                        !update.getMessage().getEntities().isEmpty() &&
                        update.getMessage().getEntities().get(0).getType().equals("bot_command");

                if (isCommand) {
                    System.out.println("【检测到指令】");

                    String command = text.split("\\s+")[0].toLowerCase();
                    switch (command) {
                        case "/start":
                            sendMessageToUser(chatId, "欢迎使用聊天机器人，你可以直接发送文字和我聊天~");
                            break;
                        case "/about":
                            sendMessageToUser(chatId, "bot作者是piouyang");
                            break;
                        case "/help":
                            sendMessageToUser(chatId, "这个是帮助");
                            break;
                        default:
                            sendMessageToUser(chatId, "未知指令： " + command);
                    }
                }
            }
            // 普通文本消息（非指令）
            else {
                // 发布消息事件
                eventPublisher.publishEvent(new TelegramMessageReceivedEvent(this, text, chatId));
            }
        }
    }

    /**
     * 监听【待发送消息事件】，统一执行发送逻辑
     * 所有业务不需要注入Bot，只发事件即可推送消息
     */
    @EventListener
    public void handleSendEvent(TelegramSendMsgEvent sendEvent) {
        Long chatId = sendEvent.getTargetChatId();
        String text = sendEvent.getMsgContent();
        sendMessageToUser(chatId, text);
    }

    // 底层发送方法，仅Bot内部使用
    public void sendMessageToUser(long chatId, String message) {
        SendMessage sendMessage = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text(message)
                .build();
        try {
            execute(sendMessage);
        } catch (TelegramApiException e) {
            System.err.println("主动发送消息失败：" + e.getMessage());
        }
    }
}