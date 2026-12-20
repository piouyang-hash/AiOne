package org.myfx.controls.aione.TgService.service.impl;

import jakarta.annotation.Resource;
import org.myfx.controls.aione.ServiceCommon.serviceEnum.AppTypeEnum;
import org.myfx.controls.aione.TgService.entity.TgUserChatRel;
import org.myfx.controls.aione.TgService.mapper.TgUserChatRelMapper;
import org.myfx.controls.aione.TgService.service.TgUserChatRelService;
import org.myfx.controls.aione.UserService.model.dto.LoginDTO;
import org.myfx.controls.aione.UserService.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;

@Service
public class TgUserChatRelServiceImpl implements TgUserChatRelService {

    @Resource
    private UserService userService;

    @Resource
    private TgUserChatRelMapper tgUserChatRelMapper;

    /**
     * 新建用户绑定，自动生成UUIDv4会话标识
     * @param userId 业务用户ID
     * @param chatId TG会话ID
     */
    @Override
    public void bindUserChat(Integer userId, Long chatId) {
        String sessionUuid = generateUUID();
        this.bindUserChat(userId, chatId, sessionUuid);
    }

    /**
     * 新建用户绑定，自定义传入会话UUID
     * @param userId 业务用户ID
     * @param chatId TG会话ID
     * @param sessionUuid AI会话唯一UUID
     */
    @Override
    public void bindUserChat(Integer userId, Long chatId, String sessionUuid) {
        // 先查询该用户是否已有绑定
        TgUserChatRel exist = tgUserChatRelMapper.selectByUserId(userId);
        if (exist != null) {
            // 已存在则更新chatId和sessionUuid
            tgUserChatRelMapper.updateChatIdByUserId(userId, chatId);
            tgUserChatRelMapper.updateSessionUuidByUserId(userId, sessionUuid);
            return;
        }
        // 不存在则新增绑定
        TgUserChatRel rel = new TgUserChatRel();
        rel.setUserId(userId);
        rel.setChatId(chatId);
        rel.setSessionUuid(sessionUuid);
        tgUserChatRelMapper.insert(rel);
    }

    /**
     * 仅传入chatId绑定（临时实现，仅用于代码跑通，完整业务逻辑待后续重构优化）
     * TODO 待优化点：
     * 1. 自动注册用户逻辑仅临时兼容，生产需要设计TG账号与系统账号关联体系
     * 2. 自动生成QQ邮箱、随机密码仅过渡方案，需完善账号绑定/授权流程
     * 3. 缺少重复TG chatId防重校验、事务一致性、异常捕获、日志埋点
     * 4. 用户注册参数固定AI_CHAT、rememberMe=true，需支持可配置
     * @param chatId TG会话ID
     */
    @Override
    @Transactional
    public void bindUserChat(Long chatId) {
        // 先根据chatId查询是否已存在绑定记录
        TgUserChatRel existRel = tgUserChatRelMapper.selectByChatId(chatId);
        if (existRel != null) {
            // TG chatId固定不变，已有绑定无需任何更新，直接返回
            return;
        }

        // 当前chatId无绑定，自动注册新用户并完成关联
        // 1. 自动生成12位QQ邮箱
        String qqEmail = generate12DigitQqEmail();
        // 2. 使用UUID生成随机密码
        String randomPwd = generateUUID();

        // 3. 组装注册DTO，固定AI_CHAT、记住我true
        LoginDTO loginDTO = new LoginDTO();
        loginDTO.setEmail(qqEmail);
        loginDTO.setPassword(randomPwd);
        loginDTO.setAppType(AppTypeEnum.AI_CHAT);
        loginDTO.setRememberMe(true);

        // 4. 调用用户注册，直接获取新增用户ID，无需再查库
        Integer userId = userService.registerUser(loginDTO);

        // 5. 复用已有绑定逻辑，自动生成sessionUuid完成TG关联
        String autoSessionUuid = generateUUID();
        bindUserChat(userId, chatId, autoSessionUuid);
    }

    /**
     * 生成12位数字QQ号 + @qq.com 邮箱
     */
    private String generate12DigitQqEmail() {
        SecureRandom random = new SecureRandom();
        // 生成12位数字，首位不能为0
        long first = random.nextLong(9) + 1;
        StringBuilder qqNum = new StringBuilder(String.valueOf(first));
        for (int i = 0; i < 11; i++) {
            qqNum.append(random.nextInt(10));
        }
        return qqNum + "@qq.com";
    }

    @Override
    public void unbindByChatId(Long chatId) {
        tgUserChatRelMapper.deleteByChatId(chatId);
    }

    @Override
    public TgUserChatRel findByChatId(Long chatId) {
        return tgUserChatRelMapper.selectByChatId(chatId);
    }

    @Override
    public Long getChatIdByUserId(Integer userId) {
        TgUserChatRel rel = tgUserChatRelMapper.selectByUserId(userId);
        return rel == null ? null : rel.getChatId();
    }

    @Override
    public String getSessionUuidByChatId(Long chatId) {
        return tgUserChatRelMapper.selectSessionUuidByChatId(chatId);
    }

    /**
     * 生成标准 UUIDv4（对齐前端crypto.randomUUID逻辑，Java安全随机实现）
     */
    private String generateUUID() {
        SecureRandom secureRandom = new SecureRandom();
        byte[] randomBytes = new byte[16];
        secureRandom.nextBytes(randomBytes);

        // UUID v4 规范：第7字节前4位=0100(4)，第9字节前2位=10
        randomBytes[6] &= 0x0F;
        randomBytes[6] |= 0x40;
        randomBytes[8] &= 0x3F;
        randomBytes[8] |= 0x80;

        return String.format("%02x%02x%02x%02x-%02x%02x-%02x%02x-%02x%02x-%02x%02x%02x%02x%02x%02x",
                randomBytes[0], randomBytes[1], randomBytes[2], randomBytes[3],
                randomBytes[4], randomBytes[5], randomBytes[6], randomBytes[7],
                randomBytes[8], randomBytes[9], randomBytes[10], randomBytes[11],
                randomBytes[12], randomBytes[13], randomBytes[14], randomBytes[15]);
    }
}