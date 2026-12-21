package org.myfx.controls.aione.AiService.service.upper;

import java.util.List;

public interface UpperAiRoleSessionMapService {

    /**
     * 删除角色聊天记录（物理删除：解绑角色 + 删除会话及关联数据）
     * 角色本身保留，会话数据删除后不可恢复
     *
     * @param roleId 角色ID
     * @param sessionUuids 会话UUID数组
     */
    void deleteRoleChatRecords(Integer roleId, List<String> sessionUuids);

}
