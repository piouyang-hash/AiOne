package org.myfx.controls.aione.TgService.entity.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

@Getter
public class TelegramSendMsgEvent extends ApplicationEvent {
    // getter
    private final Long targetChatId;
    private final String msgContent;

    public TelegramSendMsgEvent(Object source, Long targetChatId, String msgContent) {
        super(source);
        this.targetChatId = targetChatId;
        this.msgContent = msgContent;
    }

}