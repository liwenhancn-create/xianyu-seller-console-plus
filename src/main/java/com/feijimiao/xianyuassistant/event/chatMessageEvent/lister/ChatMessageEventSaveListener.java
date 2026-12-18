package com.feijimiao.xianyuassistant.event.chatMessageEvent.lister;

import com.feijimiao.xianyuassistant.entity.XianyuAccount;
import com.feijimiao.xianyuassistant.entity.XianyuChatMessage;
import com.feijimiao.xianyuassistant.event.chatMessageEvent.ChatMessageData;
import com.feijimiao.xianyuassistant.event.chatMessageEvent.ChatMessageReceivedEvent;
import com.feijimiao.xianyuassistant.mapper.XianyuAccountMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuChatMessageMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 会保存所有聊天消息
 * 
 * <p>监听 {@link ChatMessageReceivedEvent} 事件，负责将消息异步保存到数据库</p>
 * 
 * <p>特点：</p>
 * <ul>
 *   <li>使用@Async异步执行，不阻塞WebSocket消息接收</li>
 *   <li>自动去重，避免重复保存</li>
 *   <li>独立模块，与其他监听器互不影响</li>
 * </ul>
 * 
 * @author feijimiao
 * @since 1.0
 */
@Slf4j
@Component
public class ChatMessageEventSaveListener {
    
    @Autowired
    private XianyuChatMessageMapper chatMessageMapper;

    @Autowired
    private XianyuAccountMapper accountMapper;
    
    /**
     * 处理聊天消息接收事件 - 保存消息到数据库
     * 
     * @param event 聊天消息接收事件
     */
    @Async
    @EventListener
    public void handleChatMessageReceived(ChatMessageReceivedEvent event) {
        ChatMessageData messageData = event.getMessageData();
        
        // 转换为数据库实体
        XianyuChatMessage message = new XianyuChatMessage();
        org.springframework.beans.BeanUtils.copyProperties(messageData, message);
        
        int msgContentLength = message.getMsgContent() == null ? 0 : message.getMsgContent().length();
        log.info("【账号{}】[SaveListener]收到ChatMessageReceivedEvent事件: pnmId={}, contentType={}, msgContentLength={}, orderId={}",
                message.getXianyuAccountId(), message.getPnmId(), message.getContentType(), msgContentLength, messageData.getOrderId());
        
        try {
            // 检查消息是否已存在（去重）
            XianyuChatMessage existing = chatMessageMapper.findByPnmId(
                    message.getXianyuAccountId(), message.getPnmId());
            
            if (existing != null) {
                log.info("【账号{}】[SaveListener]消息已存在，跳过保存: pnmId={}", 
                        message.getXianyuAccountId(), message.getPnmId());
                return;
            }
            
            // 自己发出的消息同步回执去重：
            // 本地主动入库的回执（888 自动回复 / 999 手动回复等）已经记录了这条消息，
            // 闲鱼同步通道再推一遍的普通消息（contentType=1、sender=自己的 UNB）直接跳过，避免聊天窗里重复两遍。
            if (isSelfEchoOfLocalReply(message)) {
                log.info("【账号{}】[SaveListener]自己发出消息的同步回执已有本地记录，跳过保存: pnmId={}",
                        message.getXianyuAccountId(), message.getPnmId());
                return;
            }

            // 保存消息到数据库
            int result = chatMessageMapper.insert(message);
            
            if (result > 0) {
                log.info("【账号{}】[SaveListener]消息保存成功: pnmId={}, id={}", 
                        message.getXianyuAccountId(), message.getPnmId(), message.getId());
            } else {
                log.error("【账号{}】[SaveListener]保存消息失败: pnmId={}", 
                        message.getXianyuAccountId(), message.getPnmId());
            }
            
        } catch (Exception e) {
            // 检查是否是唯一约束冲突（消息已存在）
            if (e.getMessage() != null && e.getMessage().contains("UNIQUE constraint failed")) {
                log.info("【账号{}】[SaveListener]消息ID冲突，跳过保存: pnmId={}", 
                        message.getXianyuAccountId(), message.getPnmId());
            } else {
                log.error("【账号{}】[SaveListener]异步保存消息异常: pnmId={}, error={}", 
                        message.getXianyuAccountId(), message.getPnmId(), e.getMessage(), e);
            }
        }
    }

    /**
     * 判断当前同步消息是否为自己发出消息的普通回执，且已有内容相同的本地回执（时间差 2 分钟内）。
     */
    private boolean isSelfEchoOfLocalReply(XianyuChatMessage message) {
        try {
            if (!Integer.valueOf(1).equals(message.getContentType())
                    || message.getXianyuAccountId() == null
                    || message.getSId() == null
                    || message.getMsgContent() == null
                    || message.getMessageTime() == null
                    || message.getSenderUserId() == null) {
                return false;
            }
            XianyuAccount account = accountMapper.selectById(message.getXianyuAccountId());
            if (account == null || account.getUnb() == null || !account.getUnb().equals(message.getSenderUserId())) {
                return false;
            }
            long time = message.getMessageTime();
            return chatMessageMapper.countLocalReplyTwin(
                    message.getXianyuAccountId(), message.getSId(), message.getMsgContent(),
                    time - 120_000L, time + 120_000L) > 0;
        } catch (Exception e) {
            log.warn("【账号{}】[SaveListener]同步回执去重检查失败，按原逻辑保存: pnmId={}",
                    message.getXianyuAccountId(), message.getPnmId());
            return false;
        }
    }
}
