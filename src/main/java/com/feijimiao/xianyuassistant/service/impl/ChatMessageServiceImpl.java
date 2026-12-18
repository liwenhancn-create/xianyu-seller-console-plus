package com.feijimiao.xianyuassistant.service.impl;

import com.feijimiao.xianyuassistant.common.ResultObject;
import com.feijimiao.xianyuassistant.entity.XianyuAccount;
import com.feijimiao.xianyuassistant.entity.XianyuChatMessage;
import com.feijimiao.xianyuassistant.mapper.XianyuAccountMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuChatMessageMapper;
import com.feijimiao.xianyuassistant.controller.dto.MsgContextReqDTO;
import com.feijimiao.xianyuassistant.controller.dto.MsgDTO;
import com.feijimiao.xianyuassistant.controller.dto.MsgListReqDTO;
import com.feijimiao.xianyuassistant.controller.dto.MsgListRespDTO;
import com.feijimiao.xianyuassistant.controller.dto.MsgSessionDTO;
import com.feijimiao.xianyuassistant.controller.dto.MsgSessionReqDTO;
import com.feijimiao.xianyuassistant.controller.dto.MsgSessionRespDTO;
import com.feijimiao.xianyuassistant.service.ChatMessageService;
import com.feijimiao.xianyuassistant.context.UserContext;
import com.feijimiao.xianyuassistant.rbac.service.RbacService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 聊天消息服务实现
 * 
 * <p>职责：提供消息查询相关的服务</p>
 * <p>注意：WebSocket 消息的解析和保存现在由 SyncMessageHandler 直接处理</p>
 */
@Slf4j
@Service
public class ChatMessageServiceImpl implements ChatMessageService {

    /** 单次上下文消息查询的最大条数，防止全量导出 */
    private static final int CONTEXT_MESSAGE_LIMIT = 100;

    @Autowired
    private XianyuChatMessageMapper chatMessageMapper;

    @Autowired
    private XianyuAccountMapper accountMapper;

    @Autowired
    private RbacService rbacService;
    
    @Override
    public List<XianyuChatMessage> getMessagesByAccountId(Long accountId, int page, int pageSize) {
        rbacService.assertAccountVisible(UserContext.getUserId(), accountId);
        int offset = (page - 1) * pageSize;
        return chatMessageMapper.findByAccountId(accountId, pageSize, offset);
    }
    
    @Override
    public List<XianyuChatMessage> getMessagesBySessionId(String sessionId) {
        List<XianyuChatMessage> messages = chatMessageMapper.findBySId(sessionId);
        List<Long> visibleAccountIds = rbacService.getVisibleAccountIds(UserContext.getUserId());
        if (visibleAccountIds == null || messages == null) {
            return messages;
        }
        return messages.stream()
                .filter(message -> message.getXianyuAccountId() != null
                        && visibleAccountIds.contains(message.getXianyuAccountId()))
                .toList();
    }
    
    @Override
    public ResultObject<MsgListRespDTO> getMessageList(MsgListReqDTO reqDTO) {
        try {
            // 参数和账号归属校验：账号范围检查必须先于消息查询。
            if (reqDTO.getXianyuAccountId() == null) {
                return ResultObject.validateFailed("xianyuAccountId不能为空");
            }
            rbacService.assertAccountVisible(UserContext.getUserId(), reqDTO.getXianyuAccountId());
            
            // 设置默认值
            int pageNum = reqDTO.getPageNum() != null && reqDTO.getPageNum() > 0 ? reqDTO.getPageNum() : 1;
            int pageSize = reqDTO.getPageSize() != null && reqDTO.getPageSize() > 0 ? reqDTO.getPageSize() : 20;
            
            // 计算偏移量
            int offset = (pageNum - 1) * pageSize;
            
            // 获取当前账号的UNB（用于过滤）
            String currentAccountUnb = null;
            if (reqDTO.getFilterCurrentAccount() != null && reqDTO.getFilterCurrentAccount()) {
                XianyuAccount account = accountMapper.selectById(reqDTO.getXianyuAccountId());
                if (account != null) {
                    currentAccountUnb = account.getUnb();
                }
            }
            
            // 查询总数
            int totalCount = chatMessageMapper.countMessages(
                    reqDTO.getXianyuAccountId(),
                    reqDTO.getXyGoodsId(),
                    currentAccountUnb
            );
            
            // 查询分页数据
            List<XianyuChatMessage> messages = chatMessageMapper.findMessagesByPage(
                    reqDTO.getXianyuAccountId(),
                    reqDTO.getXyGoodsId(),
                    currentAccountUnb,
                    pageSize,
                    offset
            );
            
            // 转换为DTO
            List<MsgDTO> msgDTOList = new ArrayList<>();
            if (messages != null) {
                for (XianyuChatMessage message : messages) {
                    MsgDTO msgDTO = new MsgDTO();
                    msgDTO.setId(message.getId());
                    msgDTO.setXianyuAccountId(message.getXianyuAccountId());
                    msgDTO.setSId(message.getSId());
                    msgDTO.setContentType(message.getContentType());
                    msgDTO.setMsgContent(message.getMsgContent());
                    msgDTO.setXyGoodsId(message.getXyGoodsId());
                    msgDTO.setReminderUrl(message.getReminderUrl());
                    msgDTO.setSenderUserName(message.getSenderUserName());
                    msgDTO.setSenderUserId(message.getSenderUserId());
                    msgDTO.setMessageTime(message.getMessageTime());
                    msgDTOList.add(msgDTO);
                }
            }
            
            // 计算总页数
            int totalPage = (int) Math.ceil((double) totalCount / pageSize);
            if (totalPage == 0 && totalCount > 0) {
                totalPage = 1;
            }
            
            // 构建响应
            MsgListRespDTO respDTO = new MsgListRespDTO();
            respDTO.setList(filterSelfEchoDuplicates(msgDTOList));
            respDTO.setTotalCount(totalCount);
            respDTO.setPageNum(pageNum);
            respDTO.setPageSize(pageSize);
            respDTO.setTotalPage(totalPage);
            
            return ResultObject.success(respDTO);
            
        } catch (Exception e) {
            log.error("查询消息列表失败: accountId={}, xyGoodsId={}, filterCurrentAccount={}",
                    reqDTO.getXianyuAccountId(), reqDTO.getXyGoodsId(), reqDTO.getFilterCurrentAccount(), e);
            return ResultObject.failed("查询消息列表失败: " + e.getMessage());
        }
    }
    
    @Override
    public ResultObject<?> getContextMessages(MsgContextReqDTO reqDTO) {
        try {
            if (reqDTO.getSid() == null || reqDTO.getSid().isEmpty()) {
                return ResultObject.validateFailed("sid不能为空");
            }

            int limit = reqDTO.getLimit() != null && reqDTO.getLimit() > 0 ? reqDTO.getLimit() : 20;
            int offset = reqDTO.getOffset() != null && reqDTO.getOffset() >= 0 ? reqDTO.getOffset() : 0;
            if (limit > CONTEXT_MESSAGE_LIMIT) {
                limit = CONTEXT_MESSAGE_LIMIT;
            }

            // 按账号限定会话：不同账号可能出现相同的会话ID，只按 sid 查会把别的账号的消息混进同一个聊天窗
            Long accountId = reqDTO.getXianyuAccountId();
            if (accountId != null) {
                rbacService.assertAccountVisible(UserContext.getUserId(), accountId);
            }

            List<XianyuChatMessage> messages = chatMessageMapper.findRecentBySId(reqDTO.getSid(), accountId, limit, offset);

            // 会话按 sid 直达，绕过了账号范围切面，这里按当前用户可见账号兜底过滤
            List<Long> visibleAccountIds = rbacService.getVisibleAccountIds(UserContext.getUserId());

            List<MsgDTO> msgDTOList = new ArrayList<>();
            if (messages != null) {
                for (XianyuChatMessage message : messages) {
                    if (visibleAccountIds != null
                            && (message.getXianyuAccountId() == null
                            || !visibleAccountIds.contains(message.getXianyuAccountId()))) {
                        continue;
                    }
                    MsgDTO msgDTO = new MsgDTO();
                    msgDTO.setId(message.getId());
                    msgDTO.setXianyuAccountId(message.getXianyuAccountId());
                    msgDTO.setSId(message.getSId());
                    msgDTO.setContentType(message.getContentType());
                    msgDTO.setMsgContent(message.getMsgContent());
                    msgDTO.setXyGoodsId(message.getXyGoodsId());
                    msgDTO.setReminderUrl(message.getReminderUrl());
                    msgDTO.setSenderUserName(message.getSenderUserName());
                    msgDTO.setSenderUserId(message.getSenderUserId());
                    msgDTO.setMessageTime(message.getMessageTime());
                    msgDTOList.add(msgDTO);
                }
            }
            
            return ResultObject.success(filterSelfEchoDuplicates(msgDTOList));
            
        } catch (Exception e) {
            log.error("查询上下文消息失败: sid={}", reqDTO.getSid(), e);
            return ResultObject.failed("查询上下文消息失败: " + e.getMessage());
        }
    }

    @Override
    public ResultObject<MsgSessionRespDTO> getSessions(MsgSessionReqDTO reqDTO) {
        try {
            if (reqDTO.getXianyuAccountId() == null) {
                return ResultObject.validateFailed("xianyuAccountId不能为空");
            }
            rbacService.assertAccountVisible(UserContext.getUserId(), reqDTO.getXianyuAccountId());

            int pageNum = reqDTO.getPageNum() != null && reqDTO.getPageNum() > 0 ? reqDTO.getPageNum() : 1;
            int pageSize = reqDTO.getPageSize() != null && reqDTO.getPageSize() > 0 ? reqDTO.getPageSize() : 20;
            String keyword = (reqDTO.getKeyword() == null || reqDTO.getKeyword().trim().isEmpty())
                    ? null : reqDTO.getKeyword().trim();
            int offset = (pageNum - 1) * pageSize;

            // 获取账号 unb（用于判断最新一条是否来自买家）
            String unb = null;
            XianyuAccount account = accountMapper.selectById(reqDTO.getXianyuAccountId());
            if (account != null) {
                unb = account.getUnb();
            }

            String ownUnb = unb != null ? unb : "";
            int totalCount = chatMessageMapper.countSessions(reqDTO.getXianyuAccountId(), keyword);
            List<Map<String, Object>> rows = chatMessageMapper.findSessions(
                    reqDTO.getXianyuAccountId(), ownUnb, keyword, pageSize, offset);

            List<MsgSessionDTO> sessionList = new ArrayList<>();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    MsgSessionDTO dto = new MsgSessionDTO();
                    dto.setSid(asString(row.get("sid")));
                    dto.setBuyerName(asString(row.get("buyerName")));
                    dto.setBuyerUserId(asString(row.get("buyerUserId")));
                    dto.setXyGoodsId(asString(row.get("xyGoodsId")));
                    dto.setLastContent(asString(row.get("lastContent")));
                    dto.setLastTime(asLong(row.get("lastTime")));
                    dto.setMessageCount(asInt(row.get("messageCount")));
                    // 待回复：会话最新一条必须是买家发来的文本/图片（非我方、非本地回执类型）
                    String lastSenderUserId = asString(row.get("lastSenderUserId"));
                    Object lastTypeObj = row.get("lastContentType");
                    Integer lastContentType = lastTypeObj instanceof Number
                            ? ((Number) lastTypeObj).intValue() : null;
                    boolean pendingReply = unb != null && !unb.isEmpty()
                            && lastSenderUserId != null && !lastSenderUserId.isEmpty()
                            && !unb.equals(lastSenderUserId)
                            && lastContentType != null
                            && (lastContentType == 1 || lastContentType == 2);
                    dto.setPendingReply(pendingReply);
                    sessionList.add(dto);
                }
            }

            MsgSessionRespDTO respDTO = new MsgSessionRespDTO();
            respDTO.setList(sessionList);
            respDTO.setTotalCount(totalCount);
            respDTO.setPageNum(pageNum);
            respDTO.setPageSize(pageSize);
            respDTO.setTotalPage((int) Math.ceil((double) totalCount / pageSize));

            return ResultObject.success(respDTO);

        } catch (Exception e) {
            log.error("查询会话列表失败: accountId={}", reqDTO.getXianyuAccountId(), e);
            return ResultObject.failed("查询会话列表失败: " + e.getMessage());
        }
    }

    /** 本地主动入库的回执类型：AI/自动回复、图片回复、手动回复 */
    private static final Set<Integer> LOCAL_REPLY_TYPES = Set.of(887, 888, 997, 999);

    /** 自己发出消息的同步回执与本地回执时间差容忍窗口（毫秒） */
    private static final long ECHO_DEDUP_WINDOW_MS = 120_000L;

    /**
     * 去掉“自己发出的消息”的同步回执重复项。
     *
     * <p>发送后本地会主动写一条带身份标签的回执（888 自动回复 / 999 手动回复等），
     * 闲鱼同步通道有时还会把自己发出的同一条消息再推一遍（contentType=1、sender=自己的 UNB）。
     * 这会让聊天窗里同一条消息出现两遍，且普通回执会被误标成买家消息。这里保留带标签的回执，丢弃普通回执。</p>
     */
    private List<MsgDTO> filterSelfEchoDuplicates(List<MsgDTO> list) {
        if (list == null || list.size() < 2) {
            return list;
        }
        Map<Long, String> unbCache = new HashMap<>();
        List<MsgDTO> result = new ArrayList<>(list.size());
        for (MsgDTO current : list) {
            if (isSelfEcho(current, unbCache) && hasLocalReplyTwin(current, list)) {
                log.info("过滤自己发出消息的同步回执重复项: id={}, sid={}, type={}",
                        current.getId(), current.getSId(), current.getContentType());
                continue;
            }
            result.add(current);
        }
        return result;
    }

    private boolean isSelfEcho(MsgDTO msg, Map<Long, String> unbCache) {
        if (msg == null || !Objects.equals(msg.getContentType(), 1)) {
            return false;
        }
        if (msg.getSenderUserId() == null || msg.getXianyuAccountId() == null) {
            return false;
        }
        String unb = unbCache.computeIfAbsent(msg.getXianyuAccountId(), id -> {
            if (accountMapper == null) {
                return "";
            }
            XianyuAccount account = accountMapper.selectById(id);
            return account != null && account.getUnb() != null ? account.getUnb() : "";
        });
        return !unb.isEmpty() && unb.equals(msg.getSenderUserId());
    }

    private boolean hasLocalReplyTwin(MsgDTO echo, List<MsgDTO> list) {
        if (echo.getMsgContent() == null || echo.getMessageTime() == null) {
            return false;
        }
        String content = echo.getMsgContent().trim();
        for (MsgDTO other : list) {
            if (other == echo || other.getId() != null && other.getId().equals(echo.getId())) {
                continue;
            }
            if (other.getContentType() == null || !LOCAL_REPLY_TYPES.contains(other.getContentType())) {
                continue;
            }
            if (!Objects.equals(other.getSId(), echo.getSId()) || other.getMessageTime() == null) {
                continue;
            }
            if (Math.abs(other.getMessageTime() - echo.getMessageTime()) > ECHO_DEDUP_WINDOW_MS) {
                continue;
            }
            if (other.getMsgContent() != null && other.getMsgContent().trim().equals(content)) {
                return true;
            }
        }
        return false;
    }

    private String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private Long asLong(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    private Integer asInt(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }
}
