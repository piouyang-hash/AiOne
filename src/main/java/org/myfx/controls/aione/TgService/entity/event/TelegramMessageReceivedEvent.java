package org.myfx.controls.aione.TgService.entity.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

@Getter
public class TelegramMessageReceivedEvent extends ApplicationEvent {
    private final String message;
    private final Long chatId;

    public TelegramMessageReceivedEvent(Object source, String message, Long chatId) {
        super(source);
        this.message = message;
        this.chatId = chatId;
    }

}