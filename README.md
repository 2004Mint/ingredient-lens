# 成分镜 · 拍一下，看懂这瓶到底适不适合你

[![CI](https://github.com/2004Mint/ingredient-lens/actions/workflows/ci.yml/badge.svg)](https://github.com/2004Mint/ingredient-lens/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

把化妆品包装背面那一片没人看得完的小字，翻译成「对你」的结论：哪些成分该避开、哪些功效是概念添加、哪些限量需要注意。

> 全国高校 AI Web 开发挑战赛 · 本科 B 组
> 当前状态：**v1.1.0 国赛版（2026-12-27）**：新增宣称核验、有依据的追问（RAG）、公开接口护栏与 Docker 部署
> 产品化差距、指标与路线图：[docs/04-产品化清单.md](docs/04-产品化清单.md)
> 国赛版证据与变更：[评测记录-v2-国赛.md](docs/eval/评测记录-v2-国赛.md) · [RAG 评测](docs/eval/RAG评测记录-v1.md) · [证据问答评测](docs/eval/QA评测记录-v1.md)
> 国赛提交材料：[作品介绍文档](docs/submission/国赛作品介绍文档.pdf) · [在线版](docs/submission/national-intro.md) · [完整演示视频 7:37](docs/21-成分镜-国赛版完整演示.mp4) · [升级说明](docs/19-国赛版升级说明.md)
> 提交前填写：[submission-checklist.md](docs/submission/submission-checklist.md)
>
> 3 分钟投稿视频（屏幕演示 + Breeze-TTS-2 madara 音色 + 逐句字幕）：[docs/03-成分镜_3分钟投稿版_madara.mp4](docs/03-成分镜_3分钟投稿版_madara.mp4)。**注意：赛项要求演示视频 5–8 分钟，3 分钟版只能当补充素材。**
>
> 省赛提交版演示视频脚本（7:10，按评分表逐段对齐、含口播/分镜/导出参数）：[docs/05-演示视频脚本-省赛版.md](docs/05-演示视频脚本-省赛版.md)
>
> 自动生成的演示片（5:40 · 1080p · 小鲸鱼配音 xiaojingyu · 硬字幕）：[docs/07-成分镜-完整版.mp4](docs/07-成分镜-完整版.mp4)，流水线说明见 [docs/06-视频自动化流水线.md](docs/06-视频自动化流水线.md)

![报告页](docs/shot-report.png)

---

## 它解决什么问题

成分表不会骗人，广告会。

法规要求成分按含量从高到低排列（含量 ≤0.1% 者可任意排列）。这条规则公开、可验证，但几乎没人用它做推理。于是出现一个所有人都遇到过的情况：

> 一瓶号称「烟酰胺美白」的精华，烟酰胺排在第 12 位。它前面还有 11 个成分，含量都不低于它——它不可能是这瓶产品的主要功效成分。名字印在正面、含量排在后段，这就是我们说的**概念添加**（位次判断，不是浓度测量）。

成分镜做的事，就是把「排在第几位」这个位置信息翻译成用户能立刻理解的结论，并按用户自己的肤质、敏感史、孕期状态重新排序风险。

## 当前已实现

### 国赛版新增（v1.1.0）

- [x] **宣称核验**：输入配方后自动核验 8 条常见宣称（美白提亮 / 抗老紧致 / 保湿滋润 / 舒缓修护 / 控油 / 抗氧化 / 防晒 / 去角质），输出「位次有支撑 / 疑似概念添加 / 无对应成分 / 证据不足」四档；每条都给规则编号、对应成分与排位，**不调用模型、不测浓度、不验功效**
- [x] **有依据的追问（RAG）**：BM25（中文二元词）+ 完整成分名/别名加权的词法检索，从 119 条成分库召回 Top-4，与规则事实一起编号为来源；回答逐句标注 `[n]`，由后端校验引用范围、数字/百分比与医疗用语，不过关整段回退检索摘要；含规则事实来源与可展开原文的来源卡
- [x] **RAG 的边界**：实体识别仍走精确名/别名（不让检索决定成分是什么）；检索只负责「给模型看哪些知识」。知识检索不调用 embedding API、零额外费用
- [x] **解释接口不再信任浏览器回传的报告**：`/api/explain/stream` 与 `/api/qa/stream` 都只接收原始成分表 + 档案，由服务端重新分析后再生成；报告事实因此不能被伪造
- [x] **公开接口护栏**：按 IP 每分钟滑动窗口 + 每 IP/全站同时在飞上限 + 视觉/解释/问答全站每日预算 + 登录限流；`COSME_DEMO_MODE=true` 时收紧限额、关闭管理台 API、强制关闭自动研究（[配置示例](.env.example)）
- [x] **前端工程化**：`lib/` 全部迁到 TypeScript（类型定义在 `src/lib/types.ts`），`vue-tsc --noEmit` 零错误；Vitest 19 个单测；ESLint 0 错误；Prettier 配置；Vite 8 + Rolldown 分包；`npm audit` 0 漏洞
- [x] **可部署**：多阶段 `server/Dockerfile`、`web/Dockerfile`（Nginx 反代 + SSE 不缓冲）、`docker-compose.yml`、`.dockerignore`、`nginx.conf`；公网演示只暴露 Nginx，后端不直接对外
- [x] **证据材料**：74 个后端测试（10 类）、19 个前端单测、22 场景产品评测、5 条真实护栏调用、25 条检索评测（Hit@5 25/25、MRR@5 0.980）、5 条真实模型证据问答评测（5/5）

- [x] 成分表文本输入与切分（兼容「1,2-戊二醇」这类数字逗号）
- [x] 成分知识库：内置 75 个高频成分（含常用 CI 着色剂编号），AI 研究补全后本机当前 119 条；作用、致痘性、刺激性、孕期/敏感肌禁忌、法规限量
- [x] 成分匹配：标准名 → 别名表 → 包含匹配 → 英文编辑距离兜底
- [x] 配方梯队推断：前 5 / 6–10 / 11 位之后三档，识别概念添加
- [x] 个体化规则引擎：肤质、敏感肌、孕期三组条件
- [x] 同类风险自动合并，避免制造新的信息噪音
- [x] 报告页：结论卡、配方梯队可视化、风险分组、功效成分定位、法规提示、待补全占位
- [x] 三个示例配方，无网络也能完整演示
- [x] 拍照识别接口（需配置视觉模型密钥）：一次返回成分表与产品名，前端在产品名为空时自动填入

**交互与体验**

- [x] 双栏输入页：粘贴 / 拍照 / 示例三个入口，输入时实时显示「会切出几个成分」；拍照识别到产品名且输入框为空时自动填入
- [x] 格式自检：识别不出分隔符时提示，并支持「按空格切分」一键修复（OCR 结果常见）
- [x] 档案预设（油皮·敏感 / 干皮·耐受 / 孕期）与本地记忆，刷新不丢肤质和上次的成分表
- [x] 报告页内直接改档案，保留旧结论、后台重算，并说明「风险成分 6 → 2」这类变化
- [x] 结论可信度保护：全部未识别显示「未能解读」，识别不足显示「信息不足」，不会把「没认出来」误报成「可以放心」
- [x] 待补全成分在梯队图中占虚线占位，排位不跳号；报告不再展示未识别名单
- [x] 报告成分详情：点击梯队成分、功效成分或风险提示里的成分名，弹出成分详情卡（深度描述、风险、排位、别名、备注），支持 Esc / 点击遮罩关闭
- [x] 移动端底部固定主操作、拍照预览与失败重试、报告锚点导航
- [x] 一键复制报告（局域网 HTTP 下提供「已全选」兜底弹层）与打印样式
- [x] 语音输入与朗读：说一段成分表直接填入（Web Speech API），报告页可朗读结论；浏览器不支持时入口隐藏，音频不上传
- [x] 管理控制台 `#/admin`：顶栏 logo + 全局搜索、深色侧栏、主区域，登录后进入
- [x] 控制台概览：成分库 / 待研究 / 已确认 / 分享 KPI，最近分享与反馈、运行状态、检查清单
- [x] API 与模型：总 API + 视觉 API + 研究 API；留空字段逐项回退总 API；拉取模型、视觉测试、研究测试、保存即生效
- [x] 成分数据：待研究 / 已确认 / 已拒绝三态；119 条表格、搜索 / 角色 / 风险筛选、新增、编辑、删除、批量审核、恢复内置库；表格新增「深度描述」和「添加时间」列，默认最新添加在最顶
- [x] 成分排序：最新添加 / 最早添加 / 名称 A–Z；新增后自动切到对应状态页的第一页，最新记录置顶
- [x] 成分 AI 研究：单条 / 批量 / 研究全部待研究（单次最多 10 个）；结果带置信度、依据和一段 2–4 句深度描述，先待研究，管理台可复核
- [x] 扫描自动补全：未收录 token 先进入 **研究任务队列**，由 **研究 Agent** 跑「归一化 → 查库 → 按需调模型 → 补角色 → 校验」，**字段合法就直接收录进成分库**（source=ai / status=pending），并写完整轨迹
- [x] 研究 Agent：命中成分库直接结束（不调模型）、字段不合法换写法重试一次、角色缺失用词根规则补全、置信度 < 0.7 仍收录但打标记；每一步（工具 / 参数 / 观察 / 耗时 / 成败）都写进 trace，管理台可逐条展开
- [x] Function Calling：模型可以在补全前自己请求 `search_library` / `lookup_limit` / `list_role_examples`，Agent 执行后把结果回灌再作答；服务商不支持 `tools` 时自动退回不带工具的计划；工具轮次上限 4，用满后切 `tool_choice=none` 要求模型直接作答
- [x] MCP Server：`mcp/` 下零依赖的 stdio JSON-RPC 服务，三个只读工具 + 一个受令牌保护的写入口（`submit_research`），`node mcp/test-mcp.mjs` 10/10 通过
- [x] 研究队列：自动收录后任务转 done，管理员可查看原始名称、状态、置信度、Agent 轨迹与草稿；仍保留「通过 / 拒绝」用于人工兜底与历史遗留 review 任务
- [x] 成分对比图：每根条 = 一个成分（条长按相对排位、颜色按角色、条尾标「避/慎」），上方叠加角色构成条；与梯队视图一键切换
- [x] 依据与置信度：成分详情展示 AI 收录留下的依据原句、模型自评置信度、模型与研究时间、复核状态；这些字段在库里本来就有，现在原样透出，不带任何新生成的判断
- [x] 前台成分库卡片：有 AI 深度描述时优先展示完整描述与「AI 深度研究」标记；否则回退一句话作用
- [x] 分享报告：列表、打开、复制短链、删除；反馈：列表与搜索；系统：版本、路径、接口与安全边界
- [x] 管理令牌只存在内存（12 小时）；统计 / 分享 / 反馈 / 成分写 / AI 配置接口都要求 Bearer 令牌
- [x] 产品化：成分库（119 条可搜索/筛选）、解读方法、关于与隐私、历史报告、404
- [x] 报告资产化：产品名、分析编号、生成时间、规则库版本，本机历史最近 20 份，短链接分享
- [x] 版本与健康接口、PWA manifest / OG 分享图、后端规则引擎回归测试
- [x] 前端按需加载：管理台/成分库/历史/方法/关于各自独立 chunk；Vite 8 构建下主入口 101.5 KB（gzip 35.5）+ Vue 78.3 KB（gzip 30.3），其余路由按需加载

## 管理控制台

`http://localhost:5173/#/admin`，密码在 `~/.cosme/data/admin-password.txt`（也可用 `ADMIN_PASSWORD` 指定）。

- **布局**：顶栏 logo + 全局搜索 + 刷新 + 视觉状态 + 退出；左侧深色导航；右侧主区域。手机端侧栏变成抽屉。
- **概览**：成分库 / 待研究 / 已确认 / 分享四个 KPI，最近分享、最新反馈、运行状态、检查清单。
- **API 与模型**：总 API 是默认值；视觉 / 研究留空的字段逐项回退总 API。支持拉取模型、视觉假标签测试、研究 JSON 测试，保存立即生效。
- **成分数据**：待研究 / 已确认 / 已拒绝三个页签；支持搜索、角色、风险筛选、排序（最新添加 / 最早添加 / 名称 A–Z）、全选/批量审核、单条与批量 AI 研究、编辑、删除、恢复内置库。表格列为：成分、**深度描述**、角色/分类、风险标签、**添加时间**、状态、操作；默认最新添加在最顶，新增后自动回到对应状态页第一页。
  - 新成分写入 `ct` / `ut`；内置条目没有真实录入时间，用库版本月份（2026-10-01）作为稳定回退值，并在表格标注「内置库」。
  - 编辑只更新 `ut`，不会把老成分顶到最新；AI 新建成分按创建时间排到最前。
  - 深度描述在编辑弹窗可手改；AI 研究成功后，模型返回的 2–4 句描述会覆盖这个字段，并在前台成分卡片展示。
  - 描述留空时前台卡片回退显示一句话「作用」。
  - 待研究与已确认参与报告匹配；已拒绝只保留审计，不参与匹配。
  - 内置条目进入「待研究」；AI 研究结果也回「待研究」，参与匹配并在报告注明 AI 补全；管理台可以把条目确认为「已确认」或拒绝，确认不是收录的前置条件。
  - AI 结果会带置信度、研究模型与依据，方便复核；改动写 `~/.cosme/data/ingredients.json`，立即重建索引。
- **研究任务**：扫描到的未收录 token 会先进入 `~/.cosme/data/research-tasks.json`，由研究 Agent 处理。队列状态有五档：`queued` 排队 / `researching` 研究中 / **`review` 待复核（仅历史遗留）/ `done` 已完成 / `failed` 失败。
  - **Agent 自己写库**：字段校验通过就收录（`source=ai`、`status=pending`、带置信度与依据），不需要人工点通过；写库统一走 `ResearchCommitService`，冲突时不覆盖已有条目。
  - 置信度门槛 0.7：低于阈值**仍然收录**（否则永远认不出这个成分），但会在任务里写明「置信度 0.45 低于阈值」，管理台可见。
  - 同一成分的括号变体会自动并入已有成分：例如 `(日用)香精` 研究出标准名 `香精` 时，把 `(日用)香精` 写成 `香精` 的别名，不新增条目。判断用**精确匹配**，不会被包含匹配误并。
- **扫描自动补全 → 完整报告**：`/api/analyze` 先把未收录 token 入队；只要队列里还有成分，报告页**只显示进度**（已就绪 X / Y + 正在查哪几个），不显示任何结论；Agent 收录完成、前端轮询到队列清空后，整份报告一次性切换为完整结果。研究 API 未配置时不会卡进度页，报告照常显示并注明未收录成分未处理。
- **分享报告**：列表、打开、复制短链、删除；**用户反馈**：按时间倒序查看与搜索；**系统状态**：版本、运行时长、数据文件路径、公开接口与安全边界。
- **搜索**：顶栏全局搜索成分 / 报告编号 / 产品名 / 反馈，点结果直接跳到对应模块，并自动切到该成分的审核状态页签。
- **安全**：管理令牌只存在内存，12 小时有效；统计、分享、反馈、成分写、AI 配置接口全部要求 Bearer 令牌。数据都落在本机数据目录（默认 `~/.cosme/data`），不接第三方。

![管理控制台 · 概览](docs/shot-admin.png)

![管理控制台 · 成分数据](docs/shot-admin-ingredients.png)

## 尚未实现 / 已知边界

> 省赛时列出的「生成式解释 + SSE、知识检索、宣称核验、MCP、限流、TypeScript、Docker」已在 v1.1.0 补齐。以下是仍然诚实存在的长期项：

- [ ] 视觉模型与研究模型仍需部署者自备支持对应能力的 Key（控制台或环境变量配置）
- [ ] 成分库仍是 119 条（内置 75 + AI 研究补全），离 400+ 有差距；多数内置条目只有全局来源，**没有逐条法规条款/版本**
- [ ] 本机库 56 条 AI 研究结果里 12 条已确认、44 条「待人工复核」仍参与匹配；置信度是模型自评，不是准确率。国赛后优先补人工复核
- [ ] 双品对比、替代品推荐
- [ ] 真实用户访谈、付费验证、长期运营数据；当前商业与成本为估算而非实收
- [ ] 限流计数在单进程内存里，适用于单机演示；多实例生产应换网关限流 / Redis

---

## 技术栈

| 层 | 选型 | 说明 |
|---|---|---|
| 前端 | Vue 3 + Vite 8（Rolldown）+ TypeScript | `lib/` 已迁 TS，vue-tsc 0 错误；Vitest 19 个单测；ESLint 0 错误；组件化、无 UI 框架依赖 |
| 后端 | Spring Boot 2.7.18（Java 11 字节码） | 为了本机 JDK 11 兼容保留 2.7；测试在 JDK 11 下通过 |
| 判定 | 确定性规则引擎 | 概念添加、风险、宣称核验；模型不碰判定 |
| 知识检索 | BM25（中文二元词）+ 名称/别名加权 | 只在成分库知识片段上做召回；实体匹配仍走精确名/别名 |
| 生成 | OpenAI 兼容协议 + SSE | 结论解释流式；证据问答带 `[n]` 引用；数字/医疗用语/引用范围护栏 |
| 数据 | JSON + 内存索引 | 119 条（内置 75 + 本机 AI 补全；其中 44 条待人工复核）；单机演示规模 |
| 部署 | Docker Compose + Nginx | 多阶段构建；后端不暴露；SSE 不缓冲；demo 模式默认收紧 |

## 目录结构

```
AIWEB/
├── server/                      Spring Boot 服务（端口 8082）
│   ├── src/main/
│   │   ├── java/com/cosme/
│   │   │   ├── CosmeApplication.java
│   │   │   ├── AppMeta.java                     版本号单一来源
│   │   │   ├── controller/
│   │   │   │   ├── ApiController.java           分析 / 成分库 / 版本 / 健康 / 研究入队
│   │   │   │   ├── AdminController.java         登录、AI 配置、统计、分享、反馈
│   │   │   │   ├── AdminIngredientController.java 成分列表 / 增删改 / 审核 / 研究 / 恢复内置库
│   │   │   │   ├── AdminResearchTaskController.java 研究任务列表 / 重试 / 删除
│   │   │   │   ├── ShareController.java         分享报告短链
│   │   │   │   ├── FeedbackController.java      本机反馈
│   │   │   │   ├── ExplainController.java       结论/成分解释（服务端重算事实）
│   │   │   │   └── EvidenceQaController.java    有依据的追问 + 检索调试
│   │   │   └── service/
│   │   │       ├── IngredientRepository.java    成分库、匹配、状态、自定义覆盖与热重载
│   │   │       ├── IngredientAdminService.java  控制台成分校验、审核与 AI 结果落盘
│   │   │       ├── AnalyzeService.java          规则引擎与报告
│   │   │       ├── ClaimService.java            宣称核验（确定性，8 条宣称）
│   │   │       ├── EvidenceRetriever.java       RAG 的 R：BM25 + 名称/别名加权
│   │   │       ├── EvidenceQaService.java       RAG 编排：规则事实重算 + Top-4 来源
│   │   │       ├── ExplainService.java          SSE 解释 / 证据回答 / 护栏
│   │   │       ├── AiSettings.java              总 API / 视觉 / 研究配置对象
│   │   │       ├── AiSettingsStore.java         配置落盘 data/ai-settings.json
│   │   │       ├── AiConfigService.java         配置归并、热更新与掩码快照
│   │   │       ├── ResearchService.java         OpenAI 兼容成分研究、JSON 解析与并行批量
│   │   │       ├── ResearchTask.java            未收录成分的研究任务模型
│   │   │       ├── ResearchTaskStore.java       任务队列落盘 data/research-tasks.json
│   │   │       ├── ResearchTaskWorker.java      后台认领任务、研究写库、失败重试
│   │   │       ├── ResearchException.java       可读的研究错误
│   │   │       ├── VisionService.java           拍照识别（走视觉 API / 总 API）
│   │   │       ├── VisionSettings.java          单个 API 端点配置
│   │   │       ├── VisionSettingsStore.java     旧版视觉配置兼容读取
│   │   │       ├── VisionException.java         可读的视觉错误
│   │   │       ├── AdminAuthService.java        管理密码与令牌
│   │   │       ├── ReportStore.java             分享报告落盘 data/reports/
│   │   │       └── FeedbackStore.java           反馈落盘 data/feedback.jsonl
│   │   ├── resources/ingredients.json           成分知识库
│   │   ├── config/ApiRateLimitInterceptor.java  限流 / 并发 / 日预算 / demo 模式
│   │   └── test/java/com/cosme/                 74 个测试（规则 / 宣称 / 检索 / 护栏 / 限流）
│   ├── Dockerfile / .dockerignore               后端镜像（多阶段构建）
│   └── data/                                    本地配置与覆盖（已 gitignore）
├── web/                         Vue 3 应用（端口 5173）
│   ├── Dockerfile / nginx.conf / .dockerignore  前端镜像（Nginx + /api 反代 + SSE 不缓冲）
│   ├── tsconfig.json / eslint.config.js / .prettierrc.json
│   ├── e2e/                  Playwright 浏览器冒烟脚本（可选，本机装 Edge 后运行）
│   ├── public/                 favicon / PWA 图标 / og.png / manifest
│   └── src/
│       ├── App.vue             壳层、路由、分析编排、历史与分享
│       ├── style.css           设计变量与公共样式
│       ├── lib/
│       │   ├── text.ts         与后端一致的切分规则、输入体检（TypeScript）
│       │   ├── report.ts       结论视图、变化说明、复制文本（Node 22 可直接 import）
│       │   ├── history.ts      本机报告历史（最近 20 份）
│       │   ├── admin.ts        控制台等级/角色/风险标签
│       │   ├── format.ts       日期、运行时长、文件大小
│       │   ├── http.ts         带超时与友好报错的请求封装
│       │   ├── sse.ts          POST + SSE 流读取（跨 chunk 帧解析）
│       │   ├── speech.ts       Web Speech 输入与朗读
│       │   ├── types.ts        核心数据结构
│       │   └── __tests__/      Vitest 19 个单测（text / report / sse）
│       └── components/
│           ├── IntakePanel.vue       成分表输入、产品名、实时切分、示例
│           ├── ProfilePanel.vue      档案卡与主操作
│           ├── ProfileControls.vue   肤质/敏感/孕期控件（输入页与报告页共用）
│           ├── ReportView.vue        报告页、吸顶工具条、档案即时重算
│           ├── ClaimVerify.vue       宣称核验卡片（8 条宣称、四档结论、规则编号）
│           ├── EvidenceQa.vue        有依据的追问（来源卡、引用高亮、真实步骤）
│           ├── LadderChart.vue       配方梯队图（含待补全占位）
│           ├── IngredientDetail.vue  成分详情卡（深度描述 / 排位 / 别名）
│           ├── IngredientsView.vue   成分库（搜索 / 角色 / 风险筛选）
│           ├── MethodView.vue        解读方法
│           ├── AboutView.vue         关于、隐私、版本、反馈
│           ├── HistoryView.vue       历史报告
│           ├── AdminView.vue         控制台壳层：登录、顶栏、侧栏、全局搜索
│           ├── admin/
│           │   ├── admin.css                 控制台布局与组件样式
│           │   ├── AdminDashboard.vue        概览
│           │   ├── AdminApiPanel.vue         API 与模型
│           │   ├── AdminIngredients.vue      成分数据 CRUD
│           │   ├── AdminResearchTasks.vue    研究任务队列
│           │   ├── AdminReports.vue          分享报告
│           │   ├── AdminFeedback.vue         用户反馈
│           │   └── AdminSystem.vue           系统状态
│           ├── NotFoundView.vue      404 / 分享失效
│           └── AnimatedNumber.vue    数字过渡
├── video/                       演示视频自动化流水线（见 docs/06）
│   ├── narration.json           旁白：按段、按句
│   ├── tts-batch.ps1            逐句 TTS → audio/*.wav + durations.json
│   ├── build.mjs                生成分镜 / 时间轴 / 字幕 / 音频计划
│   ├── make-video.ps1           一条命令出片
│   ├── fix-shots.ps1            只重录指定镜头
│   ├── slides/                  技术卡静态页（vec.html / code.html）
│   └── shots/                   分镜 YAML 与片段（out/ 已 gitignore）
├── mcp/                         MCP Server：把成分库暴露给任意 MCP 客户端
│   ├── server.mjs               零依赖 stdio JSON-RPC 服务（三读一写，写入口需令牌）
│   ├── test-mcp.mjs             协议冒烟测试（10 项）
│   └── README.md                接入 Claude Desktop / Cursor 的配置示例
├── docs/
│   ├── 01-作品方案书.md
│   ├── 02-录屏脚本.md
│   ├── 03-成分镜_3分钟投稿版.mp4
│   ├── 03-成分镜_3分钟投稿版_madara.mp4
│   ├── 04-产品化清单.md
│   ├── 05-演示视频脚本-省赛版.md
│   ├── 05-口播提词.md
│   ├── 06-视频自动化流水线.md
│   ├── 07-成分镜-完整版.mp4
│   └── shot-*.png / new-*.png
└── start-server.bat / start-web.bat
```

---

## MCP / 工具集成

产品内部的研究 Agent 用 **Function Calling** 调本地工具（查成分库、查限量、按角色列示例）；
同一套能力另外做成了一个 **MCP Server**，任何支持 MCP 的客户端都能把成分库当成事实来源：

```bash
node mcp/server.mjs          # stdio，零依赖
node mcp/test-mcp.mjs        # 10 项协议冒烟测试
```

四个工具：`search_ingredient`（按中文名 / INCI / 别名查）、`lookup_limit`（查法规限量）、`list_by_role`（按角色列示例）三个只读，外加一个写入口 `submit_research`（把没收录的成分提交进研究队列）。写入口默认关闭：后端与 MCP 同时设置 `COSME_MCP_TOKEN` 才可用，10 分钟最多 10 次。
未收录时返回「不要编造」，而不是让模型自由发挥 —— 和产品同一套边界。接入配置见 [mcp/README.md](mcp/README.md)。

---

## 产品级评测

单元测试锁的是函数，锁不住整条产品行为。`docs/eval/` 是一套可直接重跑的产品级评测：
22 条真实成分表 + 5 次真实模型调用，结论取自前端同一份 `reportView()` —— 测的是用户真正看到的结论，不是接口里的原始字段。

```bash
node docs/eval/run-eval.mjs --base http://127.0.0.1:8082 --write
node docs/eval/rag-eval.mjs --base http://127.0.0.1:8082 --write
node docs/eval/qa-eval.mjs  --base http://127.0.0.1:8082 --write
```

| 维度 | 最近一次结果 |
|---|---|
| 场景用例 | 22 / 22 通过 |
| 输出护栏 | 5 / 5 通过，最终文本违规 0 次 |
| 可复现 | 22 / 22：同一输入两次调用，成分数、命中数、结论、完整序列一致 |
| 已知问题 | 0（原先「水杨酸辛酯被归到水杨酸」的已知问题已修复，并转成回归用例 A22） |

完整记录（每条用例的期望值、耗时、逐条结论、复现命令）：[docs/eval/评测记录-v1.md](docs/eval/评测记录-v1.md)。
评测请求带 `research: false`，不会往研究队列里写测试数据。

### 国赛版新增评测（v1.1.0）

| 评测 | 最近一次结果 | 记录 | 复跑 |
|---|---|---|---|
| 后端单测 | **74 / 74**，10 个测试类 | `mvn -B test` | `cd server && mvn -B -q test` |
| 前端单测 | **19 / 19**，3 个文件 | `web/src/lib/__tests__/` | `cd web && npm test` |
| 检索层（RAG-R） | **Hit@5 25/25（100%），MRR@5 0.980**；零模型调用 | [RAG评测记录-v1.md](docs/eval/RAG评测记录-v1.md) | `node docs/eval/rag-eval.mjs --base http://127.0.0.1:8082` |
| 证据问答（RAG-G，真实模型） | **5 / 5** 通过；回答平均 2.5s（含检索+生成+校验） | [QA评测记录-v1.md](docs/eval/QA评测记录-v1.md) | `node docs/eval/qa-eval.mjs --base http://127.0.0.1:8082` |
| 宣称核验 | 6 个单测；产品 22 场景中的标准示例可直接看到「烟酰胺第 12 位 → 概念添加」 | `ClaimServiceTest` | `cd server && mvn -B -Dtest=ClaimServiceTest test` |

口径：检索与问答都是小规模固定回归集，不是「回答准确率」；证据问答脚本会检查来源事件、引用编号是否越界、正文阿拉伯数字/百分比/医疗禁区词，以及是否形成模型回答（越界回退会判失败）。汇总见 [评测记录-v2-国赛.md](docs/eval/评测记录-v2-国赛.md)。

---

## 快速启动

**环境要求**：JDK 11+、Maven 3.6+、**Node 22.12+**（Vite 8 / Vitest 5 的要求；本机验证用 Node 22.20）

```bash
# 终端 1：后端（直接跑源码，不需要先打包）
cd server
mvn spring-boot:run
# 如果 8082 被其它程序占用，换一个端口并让前端指向它：
# mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=8083
# set COSME_API=http://127.0.0.1:8083   (PowerShell: $env:COSME_API="http://127.0.0.1:8083")

# 终端 2：前端
cd web
npm ci
npm run dev
```

提交前本地跑一遍质量门（与 CI 一致）：

```bash
cd web
npm run typecheck   # vue-tsc --noEmit
npm test            # Vitest 19 个
npm run lint        # ESLint：0 errors
npm run build
```

需要可分发 jar（部署、或交付前验证能打包）时：

```bash
cd server
mvn -DskipTests package
java -jar target/cosme-backend-1.0.0.jar
```

> 打包失败并报 `Unable to rename ... .jar` 时，通常是**后端还在运行**、jar 被占用：先停掉服务再打包。

浏览器打开 **http://localhost:5173**（`127.0.0.1:5173` 也可）。

也可以直接双击根目录的 `start-server.bat` 和 `start-web.bat`；只想演示的话双击 `start-demo.bat`，它会一次开两个窗口并自动打开页面。

**快速演示**：访问 `http://localhost:5173/?demo=1` 会自动跑通一条示例并直接展示报告；`?sample=2` / `?sample=3` 可直接打开另外两条示例。

页面入口：`#/ingredients` 成分库、`#/method` 解读方法、`#/history` 历史报告、`#/about` 关于与隐私、`#/admin` 管理控制台。

管理控制台：`http://localhost:5173/#/admin`。首次启动会自动生成管理密码到 `~/.cosme/data/admin-password.txt`（也可以用 `ADMIN_PASSWORD` 环境变量指定）。

![输入页：粘贴成分表、实时切分与档案](docs/shot-home.png)

![成分库：可搜索、按角色与风险筛选](docs/shot-ingredients.png)

### 数据存在哪

后端所有落盘内容（管理密码、AI 配置、成分库覆盖、研究队列、分享报告、反馈）都在**同一个数据目录**，由 `DataPaths` 统一解析：

| 优先级 | 方式 | 示例 |
|---|---|---|
| 1 | JVM 参数 | `java -Dcosme.data.dir=/srv/cosme -jar target/cosme-backend-1.0.0.jar` |
| 2 | 环境变量 | `COSME_DATA_DIR=/srv/cosme`（Windows：`set COSME_DATA_DIR=D:\cosme`） |
| 3 | 默认值 | Windows `C:\Users\<你>\.cosme\data`；macOS / Linux `~/.cosme/data` |

解析结果会打印在启动第一屏：`[数据] 目录：…（来源：默认值）`。

> 早期版本把数据放在 `server/data/` 或仓库根目录的 `data/`，会随启动目录变化——在根目录起 jar 和在 `server/` 下起，读写的是两套数据。现在两者都不再使用；从旧目录迁移只需把文件复制到上面的数据目录（同名文件以较新的为准）。

### 手机现场演示

Vite 已配置 `host: true`，同一 Wi-Fi 下手机访问 `http://<电脑局域网 IP>:5173` 即可。第一次访问 Windows 可能弹出防火墙提示，允许「专用网络」即可；前端请求仍由电脑上的 Vite 代理到本机 8082，手机侧不需要额外配置。

### 配置 AI（总 API / 视觉 / 研究）

**推荐：管理控制台 → API 与模型，保存即生效**

1. 打开 `http://localhost:5173/#/admin` 并登录；密码在 `~/.cosme/data/admin-password.txt`（首次启动自动生成，也可用 `ADMIN_PASSWORD` 指定）。
2. 先填「总 API」：Base URL、Key、默认模型。总 API 是所有功能的默认值。
3. 需要拍照识别时，在「视觉 API」填一个支持看图的多模态模型（地址 / Key 可留空回退总 API）；点「测试视觉」。
4. 需要成分 AI 研究时，在「研究 API」填一个能稳定输出 JSON 的文本模型；留空则直接用总 API。点「测试研究」用「烟酰胺」试一次。
5. 点「保存全部配置」，立即生效，不用重启。研究请求读取超时为 **30 秒**（视觉为 60 秒）；超时、空内容或非 JSON 会记录到研究任务，便于重试。

配置落在 `~/.cosme/data/ai-settings.json`，已被 `.gitignore` 排除；页面只回显掩码 Key。旧版 `vision-settings.json` 会被兼容读取成视觉覆盖块。

同一个控制台还可以维护成分数据（待研究 / 已确认 / 已拒绝）、批量 AI 研究、查看分享报告、处理反馈、检查运行状态。

改管理密码：编辑 `~/.cosme/data/admin-password.txt` 后重启后端，或用 `ADMIN_PASSWORD` 环境变量覆盖（重启生效）。

管理控制台和 API Key 只应在本机或可信局域网使用；如果要部署到公网，请加 HTTPS，并在反向代理层再做一层鉴权。

**无界面部署：环境变量**

```bat
:: 总 API（OpenAI 兼容地址）
set AI_BASE_URL=https://your-provider.example/v1
set AI_API_KEY=sk-xxxxxxxx
set AI_MODEL=your-text-model

:: 视觉覆盖（可选；不填地址/Key则回退总 API，但模型必须支持看图）
set VISION_MODEL=your-vision-model

:: 研究覆盖（可选；不填则回退总 API 的地址 / Key / 模型）
set RESEARCH_MODEL=your-text-model

java -jar target\cosme-backend-1.0.0.jar
```

完整变量清单（含 MCP 令牌、数据目录、前端代理、管理密码、公开演示护栏）见 [`.env.example`](.env.example)。注意：直接启动 java 时本项目**不会自动读取 `.env`**，这个文件只是清单模板；变量要通过系统环境变量或启动脚本设置。用 `docker compose` 时，根目录 `.env` 会被 Compose 读取并用于变量替换（见部署章节）。

视觉与研究可以是两个不同服务：分别填 `VISION_BASE_URL` / `VISION_API_KEY`、`RESEARCH_BASE_URL` / `RESEARCH_API_KEY` 即可；功能块内部再按「功能字段 → 总 API 字段」逐项回退。配置优先级：`~/.cosme/data/ai-settings.json` > 环境变量；旧版只认 `VISION_*` / `OPENAI_*` 的部署仍然可用。

未配置可用的视觉模型时，首页不显示拍照按钮，副标题也会从「拍一下」换成「粘一下」；未配置研究 API 时，未收录 token 仍会进入研究队列，但不会自动处理，报告只显示「待补全」和研究队列状态，不会列错名。

**如果拍照报 `model_not_found` / `No available channel`**：说明这个 Key 所在的分组没有开通该视觉模型。先看该服务实际开放了哪些模型（控制台里的「拉取模型」就是做这件事）：

```bash
curl -s -H "Authorization: Bearer $VISION_API_KEY" "$VISION_BASE_URL/v1/models"
```

只挑支持「看图」的模型（名字里通常有 `vl`、`vision`、`4o`、`gemini` 等）；`gpt-image-*`、`gemini-*-image-preview` 这类是**画图**模型，不能拿来做成分表识别。控制台换模型保存即可，不用重启；环境变量方式需要重启后端。识别失败时页面会显示可读原因，并提供「改用粘贴」的出口。

---

## 公网演示与 Docker 部署（国赛版）

仓库已带多阶段镜像与 Compose 配置：`server/Dockerfile`、`web/Dockerfile`、`web/nginx.conf`、`docker-compose.yml`。

```bash
# 在仓库根目录准备 .env（模板见 .env.example）：至少给出 AI_BASE_URL / AI_API_KEY / AI_MODEL
# 也可以把 AI_API_KEY 留空：只演示规则分析、宣称核验、示例与历史，解释会自动回退本地模板
docker compose up -d --build
# 打开 http://<服务器IP>:8080 （PORT 可改）
```

Compose 的默认值面向公网演示：**`COSME_DEMO_MODE=true`、`COSME_PUBLIC_RESEARCH=false`**。此时：

- 只有 Nginx 发布端口；后端只在 Compose 内网可达。Nginx 对 `/api/` 同源反代，SSE 关闭缓冲（`proxy_buffering off`），超时 180s。
- **管理台 API 全部关闭**（`/api/admin/**` → 403）。AI Key 从系统环境变量注入（`environment`），不经浏览器；演示环境不需要开放管理台。本机要在容器里配置模型时，设 `COSME_DEMO_MODE=false` 并只绑定到可信网络。
- `analyze` 不再自动把未收录成分送进研究队列——不会因评委点示例而偷偷烧额度。
- 解释/追问/视觉请求仍有每 IP 限流、并发上限和全站每日预算；详见下表。
- 登录接口也有限流（10 次/分钟/IP），防口令爆破。`X-Forwarded-For` 仅当 `COSME_TRUST_FORWARDED=true` 时采信；compose 里已启用（后端不直接暴露），自己乱设会让客户端伪造 IP。

默认限流（`ApiRateLimitInterceptor`，单进程内存计数）：

| 接口桶 | 每 IP 每分钟 | 每 IP 并发 | 全站每日预算（普通 / demo） |
|---|---:|---:|---:|
| `analyze` | 120（demo 60） | 16 | — |
| `vision` | 8（demo 4） | 2 | 240 / 60 |
| `explain`（结论 + 成分解释） | 30（demo 15） | 3 | 1500 / 375 |
| `qa`（有依据的追问） | 20（demo 10） | 3 | 800 / 200 |
| `qa/search`、`feedback`、`reports`、`admin/login` | 60 / 6 / 20 / 10 | 4 / 2 / 2 / 2 | — |

> 这些是演示级护栏，不是 DDoS 防护；多实例/正式生产应把限流与预算放到网关或 Redis。阈值在当前代码里集中定义，重启后计数清零。

## 接口

### `POST /api/analyze`

```json
{ "text": "水、甘油、烟酰胺…", "profile": { "skin": "oily", "sensitive": true, "pregnant": false } }
```

返回：结论等级与标题、风险分组、功效成分定位、配方梯队、洞察、待补全占位，以及本次入队的研究任务计数。未收录 token 会先入 `research-tasks.json`，由后台 worker 自动研究；报告 UI 不展示未识别名单，队列完成后前端会轮询并刷新报告。

可选的 `"research": false` 只给自动化评测用：跳过入队，保证评测可重复、不往队列里写测试数据（默认开启）。

当前版本对返回字段做了以下补充与调整：

| 字段 | 说明 |
|---|---|
| `sequence` | 完整排位序列，包含待补全占位（`known: false`），梯队图靠它保持排位不跳号 |
| `total` | 实际参与排位的成分数（默认上限 150） |
| `truncated` | 输入超过 150 个成分时为 `true`，报告会提示只分析了前 150 个 |
| `unknownCount` | 仍需补全的数量；UI 只显示占位，不列名称 |
| `researchEnabled` | 本次分析时研究 API 是否可用；未配置时任务仍入队，但不会自动处理 |
| `researchQueued` / `researchRunning` / `researchFailed` | 本次未收录 token 对应的任务计数；前端据此展示队列状态并轮询 |
| `researchDone` | 已完成的关联任务数（可选） |

### `POST /api/explain/stream`（SSE）

```json
{ "text": "水、甘油、烟酰胺…", "profile": { "skin": "oily", "sensitive": true, "pregnant": false } }
```

结论解释流。**只接收原始成分表 + 档案**，服务端用规则引擎重新分析后再构造事实（v1.1.0 起不再采信浏览器回传的 `report`）。事件：`step`（读取规则结论 → 生成解释 → 校验）、`delta`（真流式 token）、`replace`（断流重试 / 回退模板时整段替换）、`done`（`source: llm | template`）。模型输出经数字、百分比、医疗用语与长度闸门；不过关回退规则模板。

`POST /api/explain/ingredient/stream` 为单个成分解释，请求体是成分字段（由详情卡点开时发送）。

### `POST /api/qa/stream`（RAG · 有依据的追问）

```json
{ "question": "烟酰胺排这么靠后还有用吗？", "text": "水、甘油、烟酰胺…", "profile": { "skin": "oily", "sensitive": true } }
```

流程：**服务端重新 analyze** → 规则事实作来源 [1] → `EvidenceRetriever` 从成分库召回 Top-4 作来源 [2..] → 模型只依据编号来源回答 → 校验引用。限制：question ≤ 160 字、text ≤ 6000 字。

SSE 事件：

| type | 含义 |
|---|---|
| `step` | 真实步骤：`检索到 N 条依据` → `生成有引用的回答` → `引用编号与用语校验通过`（或回退） |
| `sources` | `{ items: [{ n, title, kind: report/ingredient, source, snippet, ref, score }] }` |
| `replace` | 最终文本 + `source: llm / template` + `reason` |
| `done` | 收尾，带最终来源 |

护栏 `ExplainService.guardEvidence`：至少一个 `[n]`；每个编号必须在真实来源范围内（支持 `[1,2]`）；摘掉引用标记后禁止阿拉伯数字、百分号、医疗用语；不过关整段回退为只复述规则结论的检索摘要。

### `GET /api/qa/search?q=…&k=5`

只读检索调试/评测入口，不调用模型。返回 `{ query, strategy: "BM25(中文二元词) + 最长成分名加权", count, items }`；`items` 含 `title / source / snippet / ref / score`。上限 `k=10`。

### `GET /api/samples`

三个示例配方，带 `hint`（演示重点）与 `tags`（如「概念添加」「孕期禁忌」），用于离线演示与示例卡片。

### `GET /api/config`

返回 `visionEnabled`、`visionModel` 与 `librarySize`。前端据此决定是否展示拍照入口，以及是否把文案从「拍一下」换成「粘一下」。

### `POST /api/vision`

`{ "image": "data:image/jpeg;base64,…" }` → 返回 `{ text, productName }`：`text` 是成分表，`productName` 是包装上读到的产品名（可能为空，前端仅在输入框为空时自动填入）。未配置模型时返回 503 并给出明确提示。

### `GET /api/version`

返回产品版本、规则库版本、成分库版本与条数、API 版本；页脚、关于页、报告编号都从这里取。

### `GET /api/ingredients`

一次返回参与匹配的成分（名称、别名、一句话作用、**深度描述**、是否 AI 研究、致痘性、刺激性、孕期/敏感提示、限量、备注）与库版本、来源；前端成分库页面用卡片展示 AI 深度描述，并在浏览器里做搜索和筛选。

AI 收录的成分还会额外带一组**证据字段**（没有就整条不下发，界面不会出现空壳区块）：

| 字段 | 含义 |
|---|---|
| `basis` | 研究时写下的依据原句：凭什么这么判断 |
| `confidence` | 模型自评置信度 0–1，**没有校准，不是准确率** |
| `model` / `researchedAt` | 用的哪个模型、什么时候研究的 |
| `source` / `reviewStatus` | 来源（`ai` / 人工）与复核状态（`pending` 待人工复核、`confirmed` 已确认） |

### 分享报告

| 接口 | 作用 |
|---|---|
| `POST /api/reports` | 保存当前报告（产品名、成分表、档案、结果、编号），返回 10 位短 ID |
| `GET /api/reports/{id}` | 按 ID 读取分享报告；不存在/已清理返回 404 |

链接形如 `http://localhost:5173/#/s/<id>`；文件存在 `~/.cosme/data/reports/`，30 天后自动清理。链接使用当前访问地址：同一台设备可直接打开；跨设备请先用局域网 IP 访问本应用再分享，公网分享需要先部署。链接包含档案信息，前端分享前会明确提示。

### `POST /api/feedback`

`{ "message": "…", "contact": "…", "page": "about" }` → 保存到 `~/.cosme/data/feedback.jsonl`，不经过第三方。

### 管理控制台接口（需登录）

| 接口 | 作用 |
|---|---|
| `POST /api/admin/login` | `{ "password": "…" }` → 12 小时内存令牌 |
| `GET /api/admin/stats` | 控制台概览：成分库状态计数、分享数、反馈数、视觉 / 研究快照、研究队列计数、版本 |
| `GET /api/admin/research/tasks` | 研究任务列表：原始名称、状态、尝试次数、错误、结果、上下文、**Agent 计划 / 轨迹 / 待复核草稿** |
| `POST /api/admin/research/tasks/{id}/approve` | 人工通过：把待复核草稿写入成分库（括号变体并成别名），任务转 `done` |
| `POST /api/admin/research/tasks/{id}/reject` | 人工拒绝：`{ reason }`，保留轨迹与原因，可重试 |
| `POST /api/admin/research/tasks/retry` | 重试失败任务：`{ ids }` 或 `{ allFailed: true }` |
| `DELETE /api/admin/research/tasks/{id}` | 删除研究任务 |
| `GET /api/admin/ai` | 总 API / 视觉 API / 研究 API；Key 只返回掩码与生效值 |
| `PUT /api/admin/ai` | 保存三块配置；`useDefault` 清空功能覆盖，留空字段回退总 API |
| `POST /api/admin/ai/models` | 拉取 OpenAI 兼容服务的模型列表 |
| `POST /api/admin/ai/research/test` | 用指定成分名测试研究，返回结构化字段与置信度（不写库） |
| `GET /api/admin/vision` | 旧版视觉配置的兼容读取；Key 只返回掩码 |
| `PUT /api/admin/vision` | 旧版视觉覆盖保存（新控制台使用 `/api/admin/ai`） |
| `POST /api/admin/vision/models` | 拉取视觉服务的模型列表 |
| `POST /api/admin/vision/test` | 用一张内置假标签真实调用一次视觉模型 |
| `GET /api/admin/reports` | 分享报告列表（元信息） |
| `DELETE /api/admin/reports/{id}` | 删除分享报告，短链立即失效 |
| `GET /api/admin/feedback` | 反馈列表（最新在前） |
| `GET /api/admin/ingredients` | 全部成分（含待研究 / 已确认 / 已拒绝）与状态计数 |
| `POST /api/admin/ingredients` | 新增成分 |
| `PUT /api/admin/ingredients?name=原标准名` | 编辑成分；`name` 用查询参数以兼容名称里的 `/` |
| `DELETE /api/admin/ingredients?name=标准名` | 删除成分 |
| `POST /api/admin/ingredients/status` | 批量审核：`{ names, status: pending/confirmed/rejected }` |
| `POST /api/admin/ingredients/research` | 批量 AI 研究已有成分（单次最多 10 个），结果回待研究 |
| `POST /api/admin/ingredients/reset` | 删除自定义覆盖，恢复内置 75 条 |

除登录外都要带 `Authorization: Bearer <token>`。管理密码在 `~/.cosme/data/admin-password.txt`，或用 `ADMIN_PASSWORD` 指定；总 API / 视觉 / 研究配置落盘在 `~/.cosme/data/ai-settings.json`，自定成分落盘在 `~/.cosme/data/ingredients.json`，研究任务落盘在 `~/.cosme/data/research-tasks.json`；它们都在数据目录里（默认 `~/.cosme/data`），不在仓库中。

---

## 测试

```bash
cd server
mvn test
```

当前 **74 个后端测试全部通过**（十个测试类，不联网、不需要 API Key；`mvn -B test` 实测）：

| 测试类 | 方法数 | 锁住什么 |
|---|---|---|
| `AnalyzeServiceTest` | 12 | 概念添加的排位判断、孕期视黄醇高风险、敏感肌开关改变风险数、未收录成分仍占位、`成分表：` 前缀清洗、中文名禁止模糊匹配、150 个成分上限、**风险计数按成分去重**、**着色剂编号只能精确匹配**、**酯类不降级成母体（生育酚乙酸酯 ≠ 生育酚）**、标签上的百分号先剥掉 |
| `ExplainGuardTest` | 13 | 数字 / 百分号 / 中文百分数拦截、9 个医疗用语拦截、长度边界、断流判定、**B5/SPF50 这类代号豁免**、**CI 77891 这类着色剂编号豁免**、**数字改写（第 N 位 / 二个→两个 / 小数不改）** |
| `ExplainFactsTest` | 4 | 喂给模型的事实（含宣称核验）不含阿拉伯数字；没有排位/致痘性时不下发这两个字段 |
| `AiSettingsTest` | 3 | 功能块换地址时 Key 不跨域回退；空覆盖块回退总 API；同地址可继承 Key |
| `ResearchAgentTest` | 13 | 命中成分库不调模型、括号写法归一、工具调用回灌、未知工具不崩、工具轮次上限与强制作答、tools 降级、低置信度仍可收录、词根规则补角色 |
| `ResearchCommitServiceTest` | 4 | 研究结论命中已有成分时并成别名（`CI 77891` → `二氧化钛`，而不是报「重名」失败；`CI 77491` 不得并进 `CI 77492`）；名字相近但实为两种物质的拒绝合并（`透明质酸` ≠ `透明质酸钠`） |
| `ClaimServiceTest` | 6 | 前 10 位有支撑 / 后段概念添加 / 无对应成分 / 有未收录时只能「证据不足」；混合前段后段都列出；同输入结果确定一致 |
| `EvidenceRetrieverTest` | 8 | 中文二元切分、视黄醇/烟酰胺/美白召回、无关符号不崩且无命中、泛问句不召回随机成分、类别问题仍能召回、结果带来源与引用 |
| `EvidenceGuardTest` | 6 | 证据回答必须有 `[n]` 且编号不越界；支持 `[1,2]`；摘引后仍拦数字/百分比/医疗词；以引用收尾算完整句 |
| `ApiRateLimitInterceptorTest` | 5 | analyze 窗口 120/min 与 60s 恢复、登录 10/min 防爆破、每 IP 并发释放、demo 关闭管理台并收紧每日预算（vision 60）、X-Forwarded-For 仅在信任时采信 |

前端也有自动化测试与质量门：

```bash
cd web
npm test             # Vitest：3 文件 19 个用例全通过（text 7 / report 8 / sse 4）
npm run typecheck    # vue-tsc --noEmit：0 错误
npm run lint         # ESLint：0 errors，0 warnings
npm run build        # Vite 8：生产构建通过
```

另外提供可选的 Playwright（`playwright-core` + 本机 Edge，不走网络下载浏览器）浏览器冒烟脚本 `web/e2e/national-smoke.mjs`：在后台 8082 + 前端 5173 都启动后运行，覆盖示例 → 报告 → 宣称核验切换 → 有依据的追问（真实模型）→ 来源卡与引用高亮，且断言 0 条 console/page error。

人工验收路径（其余流程仍保留）：首页 → 示例 → 报告（改名 / 换档案 / 分享 / 打印 / 朗读）→ 历史 → 成分库搜索 → 方法/关于 → 404 → 管理控制台（登录 / 概览 / 成分新增编辑删除 / 待研究-已确认-已拒绝 / 单条与批量 AI 研究 / **研究任务队列 → 展开 Agent 轨迹 → 通过 / 拒绝** / 分享删除 / 反馈 / API 三块配置与测试 / 搜索 / 手机侧栏）→ 语音说一段成分表 → 粘贴一个未收录成分，确认报告先显示「AI 研究队列」提示，Agent 完成后变为「等待复核」。研究接口可用本地 mock（OpenAI 兼容 `/chat/completions`）验收，不依赖真实额度。

---

## 三个关键工程决策（答辩会被问）

**1. 实体匹配绝对不用向量检索；知识检索用 BM25，两层分开。**

「羟苯甲酯」与「羟苯丙酯」、「1,2-丙二醇」与「1,2-戊二醇」，在向量空间里几乎重合，但一个是常规防腐剂、一个孕期需谨慎，混淆就是安全事故。

所以走：标准名精确匹配 → 别名表 → 括号拆分 → 「名称 + 括号注释」前缀匹配。编辑距离**仅对纯拉丁名称**启用（应对 OCR 对英文的错字），中文名一律不做模糊匹配；着色剂编号（`CI 77891`）连拉丁模糊也禁用——`CI 77491` 与 `CI 77492` 只差一位，一个是氧化铁红、一个是氧化铁黄。宁可判「待补全」，也不能张冠李戴。

这一条是实打实踩出来的：初版对中文也用了编辑距离，`1,2-戊二醇` 立刻被误判成了 `1,2-丙二醇`。

**知识检索层（RAG）是另一回事**：用户问「视黄醇孕期能用吗」，需要的是把相关成分资料找出来给模型看，不是判断瓶里有没有视黄醇。`EvidenceRetriever` 用 BM25（中文相邻二元词）+ 完整成分名/别名加权，召回 119 条成分库里的 Top-4 片段；它永远不参与「这瓶有什么」的判定。所以实体识别零容错，知识召回允许模糊。

**2. 确定性的事交给规则，解释交给模型。**

限量、禁忌、梯队位置、宣称是否「概念添加」都由规则引擎判定，不允许模型参与；模型只负责把结论写成人话、把模糊图片变成结构化文本。v1.1.0 新增两层约束：解释/追问只接收原始成分表与档案，由**服务端重新分析**构造事实，不信任浏览器回传的 report；问答只能引用检索到的编号来源，`guardEvidence` 会检查引用编号越界、正文数字/百分比与医疗用语，不过关整段回退模板。

**3. 位次证据不是功效验证。**

宣称核验只回答「有没有对应责任成分、排在第几位」：前 10 位 →「位次有支撑」；都在第 11 位之后 →「疑似概念添加」；没有对应成分 →「无对应成分」；有未收录成分又没匹配到 →「证据不足」。它不说「有效」，不测浓度，不评商品优劣；这条边界在 UI、规则文案、JSON `ruleId` 和评测里都一致。

---

## 五个交互决定（前端增强的重点）

**1. 认不出来，不等于安全。**

规则引擎只看「认出来的成分」。如果整份表都没匹配上，后端仍然会返回 `good`——直接把 `good` 渲染成绿色「可以放心」是这类工具最危险的错误。所以前端加了一层可信度判断：全部未识别 → 「未能解读」；识别覆盖率不足一半 → 「信息不足」或黄色提示；复制到聊天里的文本也同步这个口径。

**2. 换档案不跳页。**

「同一瓶东西，油皮和干皮的结论可能完全相反」是核心卖点，但旧版要改肤质必须返回输入页、重选示例、重新分析。现在报告页顶部就能「调整档案」：保留旧报告，后台静默重算，再给一句「风险成分 6 → 2 个；解除 丙二醇…」。个体化的差别被直接说出来，而不是让用户自己对比。

**3. 排位不跳号。**

待补全的成分也占一个位置。旧版梯队图只画匹配上的成分，于是第 5 位凭空消失、后面全部错位。现在接口返回完整的 `sequence`，待补全成分以虚线占位，用户看到的序号就是包装上的真实顺序。

**4. 手机上只承诺做得到的事。**

移动端把主操作固定在底部；拍照后先显示缩略图与识别状态，失败可「重试」而不是只能重选文件；没配视觉模型时，连页面文案都从「拍一下」改成「粘一下」。局域网 HTTP 下 Clipboard API 不可用，复制按钮会退化成「已全选文字」的弹层，而不是一句「复制失败」。

**5. 报告是资产，不是一次性页面。**

报告带产品名、分析编号、生成时间与规则库版本；可以改名，自动进入本机历史（最近 20 份），也能生成 `#/s/<id>` 短链分享。历史只存浏览器，分享报告存本机服务并在 30 天后清理；分享前明确提示链接包含档案信息。这样用户不是「看完就走」，而是能回看、能讨论、能拿给别人看。

---

## 商业与成本（答辩用）

**定位**：不做成分评分、不带货、不卖替代品。收入来自「把同一套可信判定能力，卖给需要反复核对成分的人」，而不是流量广告。

### 三条收入路径

| 路径 | 谁付钱 | 卖什么 | 定价假设 |
|---|---|---|---|
| C 端订阅 | 成分党 / 孕期 / 敏感肌用户 | 多瓶管理、双品对比、拍照记录、家庭档案 | 免费 3 瓶；¥6/月 或 ¥48/年 |
| B 端 API | 内容创作者、电商详情页、品牌合规 | 一次调用返回「结论 + 风险 + 依据」，可嵌进别人的产品 | ¥0.02–0.05/次，按月阶梯 |
| 私有化部署 | 品牌 / 检测机构 | 规则库 + 评测集 + 管理台，数据不出内网 | 年费制 |

### 单位成本（按公开价估算，实际以账单为准）

- 规则分析：0 次模型调用，成本约 0
- 报告解释：约 700–1200 tokens/次 → **< ¥0.01/次**
- 未收录成分研究：1.5–3k tokens/条，只在遇到新成分时触发 → **< ¥0.05/条**
- 存储：本地 JSON，单用户报告 < 100KB；分享报告 30 天清理

按 1 万日活 × 每人 3 次/日估算，模型成本约 ¥300/日；3% 付费（¥6/月）即可覆盖并留有毛利。研究队列有失败缓存、重试上限与 MCP 限流，成本不会随爬虫线性膨胀。

### 为什么是我们

- **判定可复现**：规则引擎 + 74 个后端测试 + 19 个前端单测 + 22 个产品场景 + 25 条检索评测 + 5 条证据问答，结论不靠模型运气
- **证据可追溯**：每条 AI 收录带依据原句、自评置信度与模型名，管理台可复核
- **隐私是卖点**：文本分析在本机完成，照片只在你配置的视觉服务里过一遍，不做用户画像
- **生态位**：MCP server 让「成分查询」能被任何 Agent 调用，不绑定单一前端

### 风险与边界

- 法规数据需要持续维护（《化妆品安全技术规范》更新、原料目录调整）
- 模型价格与可用性波动 → 已有模板兜底与多地址回退
- 不做医疗诊断、不承诺功效；结论只解释标签信息

---

## 演示建议

- 用「示例 · 美白精华液」演示概念添加（烟酰胺第 12 位）
- 在同一份报告的「宣称核验」里选「美白提亮」：显示「疑似概念添加」——对应成分只有烟酰胺、第 12 位、配方后段；再切一条「保湿滋润」看「位次有支撑」的对比
- 在「有依据的追问」点「为什么『烟酰胺』算概念添加？」：看它先给编号来源，再流式回答并逐句标 `[1][2]`；展开来源卡核对原文
- 用「示例 · 抗老紧致面霜」演示孕期禁忌（视黄醇）与致痘成分
- 在报告页点「调整档案」切换敏感肌，报告就地重算并显示风险变化——这是最能体现「个体化」的一步

---

## 团队信息

| 项 | 内容 |
|---|---|
| 队名 | 这把寄了 |
| 组别 | 本科 B 组 |
| 学校 | 重庆外语外事学院 |
| 队长 | 邹毅 |
| 队员 | 张渝锐 张俊豪 |
| 代码仓库 | https://github.com/2004Mint/ingredient-lens |
| 技术文档 | [docs/tech-doc/成分镜-技术文档.pdf](docs/tech-doc/成分镜-技术文档.pdf)（29 页） |
| 作品介绍文档 | [docs/submission/国赛作品介绍文档.pdf](docs/submission/国赛作品介绍文档.pdf)（13 页，2026-12-27 国赛版）· [在线版](docs/submission/national-intro.md) |
| 演示视频 | [docs/21-成分镜-国赛版完整演示.mp4](docs/21-成分镜-国赛版完整演示.mp4)（7:37，5:40 后为国赛版增补；旧的 5:40 省赛版仍在 docs/07） |
| 答辩速查 | [docs/17-答辩速查.md](docs/17-答辩速查.md) |
| 国赛评测汇总 | [docs/eval/评测记录-v2-国赛.md](docs/eval/评测记录-v2-国赛.md) |
