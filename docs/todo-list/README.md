# GoGo 完整差旅产品上线整改清单

更新日期：2026-11-01

上线目标：以机票、火车和酒店为核心，完整支持申请、审批、规划、预订支付、出票或订房确认、退改退款、行程完成、发票归集、报销审批和财务结算。

本清单共 **20 个上线阻断项**，同时包含现有代码缺陷和业务功能缺口。报销和预订全生命周期属于必须交付的能力。所有任务初始状态均为未完成；完成修复并通过对应验收、留存变更与测试证据后，才能勾选。

| 优先级 | 任务 | 含义 | 发布要求 |
| --- | --- | --- | --- |
| P0 | 01–08 | 优先解决越权、服务器执行风险、错单、重复交易和审批失真 | 必须先完成，才能开展可信的完整业务联调 |
| P1 | 09–20 | 补齐业务闭环、状态恢复、部署和验收能力 | 同样必须全部完成，才能以完整产品上线 |

完整业务链路：

申请 → 审批 → 规划与审核 → 用户确认 → 预订支付 → 出票或订房确认 → 退改与退款 → 行程完成 → 发票与费用整理 → 报销审批 → 财务结算与对账。

允许部分环节由人工处理，但必须有责任人、处理中状态、结果凭证和审计记录。人工受理不能被直接标记为操作成功。

## P0 权限与交易执行

### 01 统一资源归属与操作权限

- [ ] 修复完成并通过验收

**问题**：聊天写入、恢复、中断及部分订单检查工具没有完整验证资源归属，存在跨用户访问或操作风险。

**修复步骤**：

1. 在业务服务入口统一检查当前用户对会话、差旅单、审批单、预订记录及附件的操作权限。
2. 会话创建后固定所有者，已有会话不能被新请求覆盖归属。
3. 权限检查放在读取执行状态、写入消息和调用工具之前；失败立即返回 403，不能被降级异常处理吞掉。
4. 使用随机会话 ID 减少碰撞，同时保留独立的归属校验。

**验收条件**：用户 B 使用用户 A 的任意资源 ID，不能读取数据、写消息、恢复工具、中断任务或修改业务记录；正常用户操作不受影响。

**代码入口**：[ChatController](../../src/main/java/com/gogo/travel/controller/ChatController.java)、[ChatHistoryService](../../src/main/java/com/gogo/travel/business/chat/service/ChatHistoryService.java)、[TravelOrderReadTools](../../src/main/java/com/gogo/travel/agent/tools/TravelOrderReadTools.java)。

### 02 修复审批回调鉴权并禁用生产调试入口

- [ ] 修复完成并通过验收

**问题**：钉钉回调没有签名校验，普通登录用户可以触发审批；调试 Agent 接口也只要求登录。

**修复步骤**：

1. 分开管理员操作与外部回调的鉴权机制；回调使用供应商规定的身份验证方式。
2. 验证签名、时间及事件身份，保存事件唯一标识，防止伪造、重放及重复处理。
3. 回调只能作用于已绑定的流程实例和对应业务版本。验签接入前关闭该入口。
4. 生产环境通过配置禁用调试 Controller。

**验收条件**：普通用户不能通过回调自批申请；伪造、过期和重复回调不改变业务状态；合法回调能够正常推进对应审批。

**代码入口**：[ApprovalCallbackController](../../src/main/java/com/gogo/travel/controller/ApprovalCallbackController.java)、[SaTokenConfigure](../../src/main/java/com/gogo/travel/config/SaTokenConfigure.java)、[DebugAgentController](../../src/main/java/com/gogo/travel/controller/DebugAgentController.java)。

### 03 消除命令注入并隔离外部执行

- [ ] 修复完成并通过验收

**问题**：API Key 被拼入 `sh -c` 字符串；规划与预订 Agent 拥有较宽的 Shell 和文件权限；部分子进程超时控制未覆盖输出读取。

**修复步骤**：

1. 将预订、取消等写操作封装为结构化业务工具，按明确参数调用渠道。
2. CLI 调用使用 `ProcessBuilder` 参数列表，通过 `environment()` 传递凭证，禁止将用户输入直接拼入 Shell 命令。
3. 校验参数格式；文件访问限定在隔离工作目录，外部进程使用低权限执行环境。
4. 限制网络访问、执行时长和输出大小；超时控制覆盖输出读取，结束时回收进程及必要的子进程。

**验收条件**：引号、换行及 Shell 语法只能成为普通参数或被拒绝；Agent 无法访问应用密钥或修改工作目录之外的文件；挂起进程可被回收。

**代码入口**：[BookingWriteTools](../../src/main/java/com/gogo/travel/agent/tools/BookingWriteTools.java)、[TuniuApiKeyHook](../../src/main/java/com/gogo/travel/agent/hook/TuniuApiKeyHook.java)、[ItineraryPlanAgent](../../src/main/java/com/gogo/travel/agent/ItineraryPlanAgent.java)、[BookingAgent](../../src/main/java/com/gogo/travel/agent/BookingAgent.java)。

### 04 隔离生成的 HTML

- [ ] 修复完成并通过验收

**问题**：行程 HTML 直接进入没有 sandbox 的 iframe，可能执行脚本并接触宿主页状态。

**修复步骤**：

1. 为方案 iframe 添加严格 sandbox，禁止方案脚本执行。
2. 对 HTML 使用白名单过滤，限制链接协议和外部资源。
3. MinIO 中的方案页面采用隔离访问策略，不能绕开前端展示时的安全限制。
4. 调整自动测高等逻辑，使其适配隔离后的 iframe。

**验收条件**：包含脚本、事件属性或恶意链接的方案，不能读取登录凭证、操作父页面或代用户调用接口；正常方案仍可展示。

**代码入口**：[AgentMessageBlock](../../frontend/src/components/AgentMessageBlock.tsx)、[PlanHtmlTools](../../src/main/java/com/gogo/travel/agent/tools/PlanHtmlTools.java)、[MyTravelController](../../src/main/java/com/gogo/travel/controller/MyTravelController.java)。

### 05 保护密码凭证和敏感资料

- [ ] 修复完成并通过验收

**问题**：登录密码明文比较；配置存在默认密钥；通过聊天提交的凭证可能进入消息历史。

**修复步骤**：

1. 将登录密码迁移为带盐哈希，准备存量账号迁移或密码重置流程。
2. 生产启动拒绝默认加密密钥和演示配置；真实凭证通过受控配置注入。
3. API Key 使用专用输入和服务端注入，避免进入模型上下文及聊天原文；处理存量历史中可能保存的凭证。
4. 加密数据带密钥版本并支持轮换；发票、证件和联系方式采用受控访问，日志保留必要的脱敏字段。

**验收条件**：数据库、日志和聊天历史中没有明文密码或 API Key；密钥轮换后存量数据可用；敏感附件只能由授权用户访问。

**代码入口**：[AuthService](../../src/main/java/com/gogo/travel/business/auth/service/AuthService.java)、[ApiKeyService](../../src/main/java/com/gogo/travel/apikey/service/ApiKeyService.java)、[SecretCipher](../../src/main/java/com/gogo/travel/config/sensitive/SecretCipher.java)、[application.yml](../../src/main/resources/application.yml)。

### 06 强制执行审批政策与用户确认校验

- [ ] 修复完成并通过验收

**问题**：缓存命中会错误地得到空订单；审核将请求城市与请求自身比较；预订前置条件主要依赖提示词要求。

**修复步骤**：

1. 修复 `cachedOrder == null ? query(...) : null`，读取匹配订单 ID 的缓存对象，并校验归属。
2. 执行预订前从可信数据源重新验证所有者、审批状态、城市日期、政策及额度。
3. 审核使用数据库中的审批信息，禁止把规划请求本身作为已审批事实。
4. 持久化带版本的方案快照；用户确认绑定方案、价格、乘客和退改条件，内容变化后重新确认。
5. 所有下单路径共用服务端校验，不能通过直接调用工具绕过。

**验收条件**：缓存冷热结果一致；被拒绝、已撤销或不属于当前用户的申请不能预订；修改目的地、使用过期方案或绕过确认均被拒绝。

**代码入口**：[TravelOrderReadTools](../../src/main/java/com/gogo/travel/agent/tools/TravelOrderReadTools.java)、[ItineraryReviewTools](../../src/main/java/com/gogo/travel/agent/tools/ItineraryReviewTools.java)、[booking-agent-system.md](../../src/main/resources/prompts/booking-agent-system.md)。

### 07 实现预订防重与失败恢复

- [ ] 修复完成并通过验收

**问题**：当前先调用外部下单，再由 Hook 解析结果落库；外部成功、本地失败时会丢失记录，重试可能重复下单。

**修复步骤**：

1. 外部调用前创建本地预订操作记录，保存操作 ID、业务防重键、请求快照和状态，以唯一约束保护并发请求。
2. 渠道支持幂等键时一并传递；写操作不沿用无条件自动重试策略。
3. 超时进入“结果待核实”，先查单再决定后续操作；无法确定结果时转人工核实，禁止直接创建第二单。
4. 订单持久化和状态推进由业务服务负责，Hook 作为辅助观察；保存可重放结果，提供补偿处理和告警。

**验收条件**：重复点击、Agent 重试、超时及重启不会直接创建第二单；外部成功后的本地失败可被发现、核实并恢复。

**代码入口**：[BookingPersistenceHook](../../src/main/java/com/gogo/travel/agent/hook/BookingPersistenceHook.java)、[BookingRecordRepositoryImpl](../../src/main/java/com/gogo/travel/business/booking/repo/BookingRecordRepositoryImpl.java)、[BookingAgent](../../src/main/java/com/gogo/travel/agent/BookingAgent.java)。

### 08 约束审批状态并保留审批过程

- [ ] 修复完成并通过验收

**问题**：审批先读状态再无条件更新，并发决策可能覆盖；现有记录不足以追溯完整审批过程。

**修复步骤**：

1. 使用带预期状态或版本号的条件更新，检查影响行数，只有成功更新的请求才能推进业务。
2. 绑定实际审批人，记录操作者、时间、意见及审批对象版本。
3. 撤销或修改申请后使旧审批失效，限制合法状态转换。
4. 首版实现明确的固定审批链，并落实企业确定的审批职责分离规则。

**验收条件**：并发审批只有一个有效结果；旧流程不能批准新版本申请；撤销、拒绝、重提均保留历史，不能覆盖审计事实。

**代码入口**：[ApprovalService](../../src/main/java/com/gogo/travel/business/approval/service/ApprovalService.java)、[ApprovalRepositoryImpl](../../src/main/java/com/gogo/travel/business/approval/repo/ApprovalRepositoryImpl.java)、[TravelOrderService](../../src/main/java/com/gogo/travel/business/order/service/TravelOrderService.java)。

## P1 完整业务与稳定交付

### 09 同步支付出票与酒店确认结果

- [ ] 修复完成并通过验收

**问题**：状态枚举包含已支付、已确认等状态，实际流程主要写入“已创建”，支付后缺少可信状态更新。

**修复步骤**：

1. 沿用渠道支付页面，保存交易引用、金额及经渠道核实的支付结果。
2. 分别跟踪支付状态与履约状态，通过合法回调和定期查单推进状态。
3. 幂等处理重复和乱序事件，状态冲突时回查渠道，避免已确认结果被旧事件覆盖。
4. 前端展示状态来源、最后同步时间、处理中状态和异常原因。

**验收条件**：支付后进入出票或订房处理中，再进入已确认；支付成功但出票失败、超时未付款等分支可追踪、可处理；用户口述支付成功不能直接改变支付状态。

**代码入口**：[BookingStatus](../../src/main/java/com/gogo/travel/business/booking/entity/BookingStatus.java)、[BookingRecord](../../src/main/java/com/gogo/travel/business/booking/entity/BookingRecord.java)、[BookingPersistenceHook](../../src/main/java/com/gogo/travel/agent/hook/BookingPersistenceHook.java)。

### 10 完成取消退订改签与退款

- [ ] 修复完成并通过验收

**问题**：酒店没有完成平台取消也会被标为已取消；取消结果与资金退款尚未独立管理。

**修复步骤**：

1. 分别处理未支付取消、支付后退订退款及改签，核实每个渠道接口的适用范围。
2. 执行前展示费用和退改条件并取得确认；渠道确认后才更新取消结果。
3. 独立记录退款金额、退款进度、失败原因及改签差价。
4. 渠道不支持自动处理时创建人工任务，显示处理中状态，保存责任人及处理凭证。

**验收条件**：酒店实际未取消时不能显示取消成功；部分退款、退款失败和改签差价可查询、可对账；重复操作不重复扣费或退款。

**代码入口**：[BookingWriteTools](../../src/main/java/com/gogo/travel/agent/tools/BookingWriteTools.java)、[MyTravelController](../../src/main/java/com/gogo/travel/controller/MyTravelController.java)、[MyTravelPage](../../frontend/src/components/MyTravelPage.tsx)。

### 11 联通申请变更关联预订与行程完成

- [ ] 修复完成并通过验收

**问题**：修改或取消差旅申请尚未形成关联交通、酒店和费用处理的完整闭环。

**修复步骤**：

1. 申请变更后生成影响清单，列出受影响预订、退改费用及需重新审批的内容。
2. 新审批通过后按确认方案逐项执行，保存每个子操作的成功、失败和待处理状态。
3. 部分成功时保留已完成事实，提供后续重试、替代方案或人工处理入口。
4. 分别记录行程履约完成与费用结算完成，未退款和未结算事项继续可见。

**验收条件**：修改日期、取消整趟差旅、交通成功但酒店失败等场景，不遗漏外部订单，不把部分完成显示为全部完成；差旅单能够按明确规则进入完成状态。

**代码入口**：[TravelOrderService](../../src/main/java/com/gogo/travel/business/order/service/TravelOrderService.java)、[TravelOrderWriteTools](../../src/main/java/com/gogo/travel/agent/tools/TravelOrderWriteTools.java)、[TravelOrderStatus](../../src/main/java/com/gogo/travel/business/order/entity/TravelOrderStatus.java)。

### 12 实现报销入口附件上传与发票识别

- [ ] 修复完成并通过验收

**问题**：报销 Agent 和三个报销工具均为空实现，没有可用的附件处理链路。

**修复步骤**：

1. 沿用现有 Agent、Tool、Service 分层实现报销，在 Master 注册报销工具并同步提示词。
2. 增加发票上传接口和前端入口，校验文件类型与大小，将附件保存到私有对象存储。
3. 工具接收服务端生成的附件 ID，并验证用户权限，避免直接信任任意外部图片 URL。
4. 保存 OCR 原始结果、结构化字段及置信度，支持用户复核和修改低置信度内容。

**验收条件**：用户能够上传发票、查看和纠正识别结果；模糊、重复及异常格式文件有明确状态；无法访问其他用户附件；调用报销能力不再返回空实现或不存在的工具。

**代码入口**：[ReimbursementAgent](../../src/main/java/com/gogo/travel/agent/ReimbursementAgent.java)、[ReimbursementTools](../../src/main/java/com/gogo/travel/agent/tools/ReimbursementTools.java)、[MasterAgent](../../src/main/java/com/gogo/travel/agent/MasterAgent.java)、[ChatWindow](../../frontend/src/components/ChatWindow.tsx)。

### 13 实现费用归集报销计算与防重

- [ ] 修复完成并通过验收

**问题**：缺少报销单、费用明细及发票占用关系，无法可靠计算实际应报金额。

**修复步骤**：

1. 增加发票、报销单、费用明细及关联记录，绑定差旅单与预订，保存原始凭证引用。
2. 金额使用 `BigDecimal` 和数据库定点数，明确币种、计算及舍入规则；涉及外币时保存经企业确认的汇率依据和快照。
3. 区分员工垫付、企业已支付、已退款等费用，计算员工实际应付金额，处理超标说明和费用调整。
4. 根据发票唯一标识及数据库约束防止并发重复报销；提交时保存费用和政策快照。

**验收条件**：同一发票不能重复结算；企业已支付费用不会再次付给员工；退款、超标和调整均可解释计算依据；汇总金额与明细一致。

**代码入口**：[ReimbursementTools](../../src/main/java/com/gogo/travel/agent/tools/ReimbursementTools.java)、[TravelPolicyService](../../src/main/java/com/gogo/travel/business/policy/service/TravelPolicyService.java)、[schema.sql](../../src/main/resources/db/schema.sql)。

### 14 实现报销审批财务复核与结算

- [ ] 修复完成并通过验收

**问题**：没有从报销申请推进到实际结算的业务路径。

**修复步骤**：

1. 扩展现有审批能力，区分差旅审批与报销审批，首版采用明确的业务审批和财务复核流程。
2. 实现草稿、已提交、已驳回、已批准、待结算、已结算及结算失败等状态，限制角色可执行的操作。
3. 支持撤回、驳回及重提，重提产生新版本并保留历史决定。
4. 记录实际结算金额、时间、操作人和支付凭证；结算有独立防重机制及失败处理入口。

**验收条件**：一笔费用可从发票进入报销单并完成审批和结算；撤回、驳回、重提和支付失败均可处理；只有可信结算结果能标记已结算，重复操作不能重复付款。

**代码入口**：[ReimbursementTools](../../src/main/java/com/gogo/travel/agent/tools/ReimbursementTools.java)、[ApprovalService](../../src/main/java/com/gogo/travel/business/approval/service/ApprovalService.java)、[AdminApprovalPage](../../frontend/src/components/AdminApprovalPage.tsx)、[schema.sql](../../src/main/resources/db/schema.sql)。

### 15 修复执行中断与跨节点恢复

- [ ] 修复完成并通过验收

**问题**：旧任务清理可能删除新任务；共享恢复路径没有完整验证待回复工具 ID，也缺少一次性消费保护。

**修复步骤**：

1. 为每轮任务增加执行 ID，注册、广播、暂停、恢复和清理均绑定该 ID。
2. 跨节点协调同一会话的执行权，旧执行失去执行权后不能继续写入新状态。
3. 恢复前验证用户、会话、执行 ID 和工具 ID，原子领取待处理交互，拒绝过期或重复回复。
4. 明确断线、超时和进程退出后的执行状态；保留已发生的外部业务事实，通过任务 07 恢复交易结果。

**验收条件**：连续发送、停止后重发、重复回答、跨节点恢复和延迟广播，不误杀新任务、不重复执行写工具；旧清理回调不能删除新任务。

**代码入口**：[ChatAgentExecutor](../../src/main/java/com/gogo/travel/agent/service/ChatAgentExecutor.java)、[AgentExecutionRegistry](../../src/main/java/com/gogo/travel/agent/registry/AgentExecutionRegistry.java)、[AgentInterruptBroadcast](../../src/main/java/com/gogo/travel/agent/session/AgentInterruptBroadcast.java)、[PendingToolSessionStore](../../src/main/java/com/gogo/travel/agent/session/PendingToolSessionStore.java)。

### 16 修复前端隔离与历史恢复

- [ ] 修复完成并通过验收

**问题**：SSE 更新当前选中的会话；退出登录未清空聊天 Store；结构化展示数据没有完整持久化。

**修复步骤**：

1. SSE 回调固定携带会话 ID 和执行 ID，Store 按明确目标更新，忽略过期执行的事件。
2. 登出时终止连接并重置用户的聊天、交互和页面状态；账号切换后重新加载数据。
3. 服务端持久化可恢复的消息快照、卡片、方案引用和待处理交互。
4. 刷新或重连后恢复快照及当前任务状态，并防止重复提交业务操作。

**验收条件**：生成过程中切换聊天不串消息；换账号不残留前一用户数据；刷新后可恢复方案和待确认事项，且不会重复下单或审批。

**代码入口**：[chatStore](../../frontend/src/store/chatStore.ts)、[Sidebar](../../frontend/src/components/Sidebar.tsx)、[ChatWindow](../../frontend/src/components/ChatWindow.tsx)、[ChatAgentExecutor](../../src/main/java/com/gogo/travel/agent/service/ChatAgentExecutor.java)、[ChatHistoryService](../../src/main/java/com/gogo/travel/business/chat/service/ChatHistoryService.java)。

### 17 修复规划约束版本与数据准确性

- [ ] 修复完成并通过验收

**问题**：规划结果按城市和出发日期定位，缺少可靠方案版本；组合规模没有硬上限；缺失价格可能被默认值掩盖。

**修复步骤**：

1. 为方案分配稳定 ID 和版本，绑定差旅单、去返日期、候选来源和报价时间，与任务 06 共用确认快照。
2. 先过滤硬性违规候选；审核要求剔除时使用明确排除集合，不能只依赖偏好打零分。
3. 补齐当日往返、跨夜交通、零住宿等边界；保留币种、税费和时间信息，缺失价格不得按零价参与推荐。
4. 限制候选数量和组合上限，避免将无限增长的笛卡尔积全部放入内存。

**验收条件**：同一天出发、不同返程的方案不互相覆盖；未知价格不能被当成零价推荐；被剔除选项不会再次当选；订单确认可追溯具体方案版本；达到规模上限时有明确处理结果。

**代码入口**：[ItineraryPlanStore](../../src/main/java/com/gogo/travel/agent/tools/store/ItineraryPlanStore.java)、[ItineraryPlanReadTools](../../src/main/java/com/gogo/travel/agent/tools/ItineraryPlanReadTools.java)、[ItineraryPlannerTools](../../src/main/java/com/gogo/travel/agent/tools/ItineraryPlannerTools.java)、[CandidateRanker](../../src/main/java/com/gogo/travel/agent/tools/planner/CandidateRanker.java)、[SearchResultConverter](../../src/main/java/com/gogo/travel/agent/tools/planner/SearchResultConverter.java)。

### 18 统一失败超时熔断与成功语义

- [ ] 修复完成并通过验收

**问题**：熔断器不能识别常见业务错误；偏好保存失败仍可能返回成功；方案上传失败时的成功提示不准确。

**修复步骤**：

1. 统一工具结果结构，区分成功、业务拒绝、可重试失败、结果未知和等待用户。
2. 熔断器读取结构化错误，覆盖天气与新闻工具返回的业务错误。
3. 设置工具超时、每用户并发、输入规模和模型调用预算，避免无限等待或资源失控。
4. 持久化操作返回真实结果，失败保留重试入口；交易写操作统一遵守任务 07 的核实与防重规则。

**验收条件**：模型、天气、Redis、MinIO 和渠道故障下，不假报成功、不无限等待；恢复后可继续处理；写操作不会因重试重复执行。

**代码入口**：[ToolCircuitBreakerHook](../../src/main/java/com/gogo/travel/agent/hook/ToolCircuitBreakerHook.java)、[DestinationLiveTools](../../src/main/java/com/gogo/travel/agent/tools/DestinationLiveTools.java)、[PreferenceController](../../src/main/java/com/gogo/travel/controller/PreferenceController.java)、[PlanHtmlTools](../../src/main/java/com/gogo/travel/agent/tools/PlanHtmlTools.java)。

### 19 完成部署迁移审计与故障恢复

- [ ] 修复完成并通过验收

**问题**：JAR 内知识库资源读取失败；数据库主要依赖初始化脚本；订单与财务数据缺少经过验证的恢复与审计流程。

**修复步骤**：

1. 用资源流读取 JAR 内文件，解析器要求路径时复制到临时文件并清理。
2. 提供版本化数据库迁移，分离生产与演示配置，固定 CLI 和 MCP 版本，形成可重复的启动与升级步骤。
3. 为申请、审批、预订、退款和报销记录关联 ID 与操作审计；隐藏业务记录和删除聊天不能删除交易事实。
4. 增加未知订单、同步积压、结算失败等告警，完成备份恢复和升级回滚验证。

**验收条件**：干净环境可按文档启动；升级不丢订单和审批历史；恢复后能继续对账；关键操作可追溯操作者、对象、时间及结果。

**代码入口**：[RagKnowledgeConfig](../../src/main/java/com/gogo/travel/config/RagKnowledgeConfig.java)、[schema.sql](../../src/main/resources/db/schema.sql)、[application.yml](../../src/main/resources/application.yml)、[logback-spring.xml](../../src/main/resources/logback-spring.xml)、[MyTravelController](../../src/main/java/com/gogo/travel/controller/MyTravelController.java)。

### 20 建立业务验收与持续集成发布门禁

- [ ] 修复完成并通过验收

**问题**：单元测试通过不能证明跨服务、跨页面和真实渠道流程正确；前端 lint 未通过；文档、提示词与工具注册存在不一致。

**修复步骤**：

1. 将本清单中的实际缺陷补为回归测试，覆盖授权、条件更新、订单防重、缓存边界和状态恢复。
2. 补充渠道契约测试、跨节点恢复测试与浏览器业务流程测试。
3. CI 执行后端测试、前端构建与 lint、打包启动检查；修复阻塞检查的错误。
4. 同步工具注册、提示词、界面能力和文档，确保所有公开入口都对应已实现且可验收的功能。
5. 完成下表中的整体验收并保留业务记录、测试结果及必要的渠道联调证据。

**整体验收条件**：

| 场景 | 必须证明的结果 |
| --- | --- |
| 正常差旅 | 从申请、审批到预订、履约、报销和结算完整完成 |
| 退订退款 | 支付后退订、部分退款及报销金额调整正确 |
| 部分成功 | 交通成功、酒店失败时，状态和后续处理准确 |
| 请求不确定 | 超时、重启、回调丢失后，不重复下单、不丢记录 |
| 并发与隔离 | 跨用户、跨会话、跨节点操作不串数据、不重复执行 |
| 人工接管 | 有受理人、处理中状态、处理凭证和最终结果 |
| 部署恢复 | 安装、升级、回滚及备份恢复后仍能核对业务数据 |

**代码入口**：[后端测试](../../src/test/java/com/gogo/travel)、[frontend/package.json](../../frontend/package.json)、[提示词](../../src/main/resources/prompts)、[项目 README](../../README.md)。

## 实施顺序与依赖

测试随各项修复一起完成，最后再执行整体验收。

| 阶段 | 主要任务 | 完成条件 |
| --- | --- | --- |
| 第一阶段 | 01–08；同时完成 19 中的资源加载、配置与数据库迁移 | 权限可信，审批和交易写入有约束，可部署联调 |
| 第二阶段 | 09–14，完成预订与报销链路 | 可从申请走到实际结算，异常分支有明确处理路径 |
| 第三阶段 | 15–18；完成 19 中的监控、审计与恢复 | 多会话、多节点及外部故障下可恢复、不串数据 |
| 第四阶段 | 20 的整体验收 | 全部上线阻断项关闭，渠道与业务验收通过 |

关键依赖：

- 06 与 17 共用方案 ID、版本和确认快照，需要先确定数据契约。
- 07 是 09–11 的交易可靠性基础，必须先实现操作记录、防重和结果核实。
- 08 的审批状态与审计能力可供 14 的报销审批复用。
- 12 → 13 → 14 组成发票、费用、审批结算链路，不能以仅接通 OCR 作为报销完成标准。
- 15 与 16 共用会话 ID 和执行 ID，后端事件与前端 Store 的契约必须一致。
- 19 中的迁移与审计要求应随各业务功能落地，避免上线前补录交易事实。

## 渠道能力核实

仓库中的途牛文档主要描述搜索、下单及部分取消，不能据此认定当前账号已具备支付回调、查单、退款和改签接口。相关工作需要尽早核实，作为任务 07、09、10、11 的实施输入。

| 核实内容 | 需要落实的结果 |
| --- | --- |
| 下单幂等与查单 | 确认是否支持请求幂等键、查询标识，以及超时后如何核实订单是否已创建 |
| 支付与履约同步 | 明确回调或查单接口、身份验证、事件标识、状态映射和同步时效 |
| 取消退订与改签 | 明确各品类的接口范围、费用确认方式、处理状态和失败处理 |
| 退款与对账 | 明确退款标识、金额、部分退款、最终结果及对账依据 |
| 人工处理 | 自动接口不可用时，落实责任人、处理时限、状态更新和凭证要求 |

无法自动处理且没有可审计人工流程的能力，仍然是上线阻断项。第三方接口返回“已受理”时，应保留处理中状态，不能直接对用户宣称最终成功。

## 任务关闭标准

每项任务完成前，应具备对应代码变更、适用的回归测试、验收结果及必要的迁移或运行说明。涉及渠道调用、资金状态或人工处理的任务，还需保留联调证据或流程验证记录。

全部 20 项满足关闭标准后，才能按完整差旅产品发布。实施沿用现有 Spring Boot、业务服务和 Agent 分层，优先完成业务约束与数据闭环。
