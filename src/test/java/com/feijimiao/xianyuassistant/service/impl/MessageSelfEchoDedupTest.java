package com.feijimiao.xianyuassistant.service.impl;

import com.feijimiao.xianyuassistant.context.UserContext;
import com.feijimiao.xianyuassistant.controller.dto.MsgContextReqDTO;
import com.feijimiao.xianyuassistant.controller.dto.MsgDTO;
import com.feijimiao.xianyuassistant.entity.XianyuAccount;
import com.feijimiao.xianyuassistant.entity.XianyuChatMessage;
import com.feijimiao.xianyuassistant.mapper.XianyuAccountMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuChatMessageMapper;
import com.feijimiao.xianyuassistant.rbac.service.RbacService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 3.5.37 P0 回归：消息方向与重复修复。
 * <p>1) 自己发出消息的同步回执（contentType=1、sender=自己 UNB）与本地回执（888 等）内容相同且时间相近时，只保留本地回执；</p>
 * <p>2) 会话上下文按 xianyuAccountId 限定，避免多账号共用会话 ID 时串消息。</p>
 */
@ExtendWith(MockitoExtension.class)
class MessageSelfEchoDedupTest {

    @Mock
    private XianyuChatMessageMapper chatMessageMapper;
    @Mock
    private XianyuAccountMapper accountMapper;
    @Mock
    private RbacService rbacService;

    @InjectMocks
    private ChatMessageServiceImpl service;

    @BeforeEach
    void setUp() {
        UserContext.set(7L, "admin");
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void selfEchoOfAutoReplyIsHiddenAndLocalReplyKept() {
        XianyuAccount account = new XianyuAccount();
        account.setId(1L);
        account.setUnb("own-unb");
        when(accountMapper.selectById(1L)).thenReturn(account);

        XianyuChatMessage echo = new XianyuChatMessage();
        echo.setId(10L);
        echo.setXianyuAccountId(1L);
        echo.setSId("s-1@goofish");
        echo.setContentType(1);
        echo.setSenderUserId("own-unb");
        echo.setSenderUserName("我");
        echo.setMsgContent("发货链接");
        echo.setMessageTime(1_000L);

        XianyuChatMessage localReply = new XianyuChatMessage();
        localReply.setId(11L);
        localReply.setXianyuAccountId(1L);
        localReply.setSId("s-1@goofish");
        localReply.setContentType(888);
        localReply.setSenderUserId("own-unb");
        localReply.setSenderUserName("AI助手");
        localReply.setMsgContent("发货链接");
        localReply.setMessageTime(4_000L);

        when(chatMessageMapper.findRecentBySId("s-1@goofish", 1L, 20, 0))
                .thenReturn(List.of(localReply, echo));
        when(rbacService.getVisibleAccountIds(7L)).thenReturn(List.of(1L));

        MsgContextReqDTO req = new MsgContextReqDTO();
        req.setSid("s-1@goofish");
        req.setXianyuAccountId(1L);

        var result = service.getContextMessages(req);

        List<MsgDTO> data = (List<MsgDTO>) result.getData();
        assertThat(data).extracting(MsgDTO::getId).containsExactly(11L);
        assertThat(data.get(0).getContentType()).isEqualTo(888);
        verify(rbacService).assertAccountVisible(7L, 1L);
        verify(chatMessageMapper).findRecentBySId("s-1@goofish", 1L, 20, 0);
    }

    @Test
    void buyerTextMessageIsNotTreatedAsSelfEcho() {
        XianyuChatMessage buyer = new XianyuChatMessage();
        buyer.setId(20L);
        buyer.setXianyuAccountId(1L);
        buyer.setSId("s-1@goofish");
        buyer.setContentType(1);
        buyer.setSenderUserId("buyer-unb");
        buyer.setSenderUserName("买家");
        buyer.setMsgContent("在吗");
        buyer.setMessageTime(2_000L);

        when(chatMessageMapper.findRecentBySId("s-1@goofish", null, 20, 0)).thenReturn(List.of(buyer));
        when(rbacService.getVisibleAccountIds(7L)).thenReturn(List.of(1L));

        MsgContextReqDTO req = new MsgContextReqDTO();
        req.setSid("s-1@goofish");

        var result = service.getContextMessages(req);

        List<MsgDTO> data = (List<MsgDTO>) result.getData();
        assertThat(data).extracting(MsgDTO::getId).containsExactly(20L);
    }
}
