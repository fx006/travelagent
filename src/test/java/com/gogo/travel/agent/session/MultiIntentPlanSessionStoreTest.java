package com.gogo.travel.agent.session;

import io.agentscope.core.plan.model.Plan;
import io.agentscope.core.plan.model.SubTask;
import io.agentscope.core.session.Session;
import io.agentscope.core.state.PlanNotebookState;
import io.agentscope.core.state.SimpleSessionKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link MultiIntentPlanSessionStore} 单元测试：多意图计划「是否仍未结束」的判定。
 *
 * @author Hollis
 */
@ExtendWith(MockitoExtension.class)
class MultiIntentPlanSessionStoreTest {

    private static final String SESSION_ID = "session-1";

    private static final String STATE_FIELD = "planNotebook_state";

    @Mock
    private Session session;

    @InjectMocks
    private MultiIntentPlanSessionStore store;

    @Test
    void shouldReturnFalseWhenNoPlanNotebookState() {
        when(session.get(any(), eq(STATE_FIELD), eq(PlanNotebookState.class)))
                .thenReturn(Optional.empty());

        assertFalse(store.hasOngoingPlan(SESSION_ID));
    }

    @Test
    void shouldReturnFalseWhenPlanAlreadyFinished() {
        // finish_plan 会把 currentPlan 置空后落库，此后的继续信号应回到常规路由逻辑
        when(session.get(any(), eq(STATE_FIELD), eq(PlanNotebookState.class)))
                .thenReturn(Optional.of(new PlanNotebookState(null)));

        assertFalse(store.hasOngoingPlan(SESSION_ID));
    }

    @Test
    void shouldReturnTrueWhenPlanStillAttached() {
        Plan plan = new Plan("处理用户的多项请求", "顺序执行", "全部完成",
                List.of(new SubTask("任务 1", "查天气", "天气结论"),
                        new SubTask("任务 2", "提差旅申请", "审批已提交")));
        when(session.get(any(), eq(STATE_FIELD), eq(PlanNotebookState.class)))
                .thenReturn(Optional.of(new PlanNotebookState(plan)));

        assertTrue(store.hasOngoingPlan(SESSION_ID));
    }

    @Test
    void shouldReadPlanFromMasterAgentSessionKey() {
        when(session.get(any(), eq(STATE_FIELD), eq(PlanNotebookState.class)))
                .thenReturn(Optional.empty());

        store.hasOngoingPlan(SESSION_ID);

        // key 必须与 MasterAgent 的「sessionId:agentName」约定一致，否则永远读不到计划
        verify(session).get(eq(SimpleSessionKey.of("session-1:MasterAgent")),
                eq(STATE_FIELD), eq(PlanNotebookState.class));
    }

    @Test
    void shouldReturnFalseOnBlankSessionId() {
        assertFalse(store.hasOngoingPlan(null));
        assertFalse(store.hasOngoingPlan("  "));
        verifyNoInteractions(session);
    }

    @Test
    void shouldReturnFalseWhenSessionReadFails() {
        // 读 Session 失败不能阻塞路由，按「没有进行中的计划」处理
        lenient().when(session.get(any(), eq(STATE_FIELD), eq(PlanNotebookState.class)))
                .thenThrow(new IllegalStateException("redis down"));

        assertFalse(store.hasOngoingPlan(SESSION_ID));
    }
}
