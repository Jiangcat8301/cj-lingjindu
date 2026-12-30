# Changelog

本文件记录灵津渡（cj-lingjindu）这个项目本身的所有值得注意的变更。

格式基于 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，
版本号遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

当前版本 **手机端 0.6.2 / `versionCode` 17，眼镜端 0.5.10 / `versionCode` 13**（已发布 [v0.6.2](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.6.2)）。
v0.1.0 之前的所有工作都在同一条开发线上完成，下方按日期逐段列出，方便追溯每项能力是什么时候落地的。

## [v0.6.2] — 2026-12-30

仅手机端 bump：`versionName` `0.6.1` → `0.6.2`，`versionCode` 16 → 17；眼镜端未动（`0.5.10` / 13）。协议未变（未新增帧），可与旧眼镜端混装。

### Added — 手机 chat 预览图人脸框 + 长按改人名（手机端）

- **识别到的人脸在 chat 预览图上画框**：`FaceRecognizer.analyze()` 把已选出的最大脸的 ML Kit `boundingBox`
  按解码图宽高归一化成 `[l,t,r,b]`（0..1）随 `Recog.box` 返回；`message` 表 DB v10 → v11 新增 `face_box TEXT`，
  `insertFaceImage` 识别完把框格式化（4 位小数）和结果一起写入（`setFaceResult(..., box)`）；
  `ImageBubble` 在图片上叠一层 `Canvas(matchParentSize)` 按归一化坐标画紫色圆角描边（`accent3`）。
  只框最大那张脸；`face.unknown` 也画框；`face.noface` / 报错无框；老消息 `face_box=''` 不画框（不重跑识别）。
- **长按已识别的姓名结果行改人名**：`face.match|姓名` 的紫色结果块挂 `combinedClickable` 长按 →
  弹「更改人名」框（预填当前姓名，「放弃 / 确认」）→ 本条结果改成新名，并重新分析这张图拿 embedding 后
  `db.faceEnroll(新名, "", v)` 把这张脸学到新名字名下（已有同名就加模板、没有就新建人；不改旧人的名字、
  不删旧模板），最后回推眼镜 `T_FACE` 刷新该条。`face.noface` / `face.error` 行不可改。
  新增 i18n `face.rename.title` / `face.rename.done`（中英）。

### Added — 手机自动探测/回写内网地址（手机端）

- `App.kt` 新增 `ensureLan()`：原 `base_lan` 探活不通时，按手机当前 Wi-Fi / 以太网网段（最多扫 /24，48 并发）扫该 agent 的端口 + `/p/<profile>/health`，命中即把新地址写回 `base_lan` 并提示「内网地址已更新：<base>」。
- 蜂窝网（无内网 IPv4 前缀）直接走外网、不做内网探活；内网不可达的负缓存 30s（`FAIL_TTL_MS`），网络变化即清。
- 新增 i18n `agent.lanUpdated`（中英）。

### Added — 人脸库跨主机同步：common wiki 当交换通道（agent + 手机端）

- **`face.py export / import / migrate` 三个子命令**（stdlib-only，不需要 venv）：`face.db` 是每台主机各自的运行时缓存，
  跨主机共享走 common wiki 里的独立目录 `人脸库/<词条名>/`：`person.json`（元信息）+ 一条模板一个
  `tpl-<sha16>.json`（base64 float32×512）。文件名 = 向量内容 sha16 → 同一条模板在任何机器同名同内容 → git 自动合并。
- **`person_id` 改用 wiki 词条名**（不再是随机 hex）→ 跨主机同一个人天然落同一条记录；手机端新建人物用**人名**当主键，
  电脑端 export/import 按 name 去 wiki 解析成词条名。**wiki 没词条 → 回落用名字本身**（`sync_server` 新建、
  `face.py migrate` 目标、`export_db` 目录名三处同口径；不统一会 export 按名建目录、import 找不到原 hex 行 → 重复建人）。
- **`migrate`**：一次性把旧库 hex id 映射成词条名（输出 `mapped` / `unmapped`，不覆盖已有 id）。
- 人物词条只写元信息（模板数 / 模型版本 / 时间 / 模板文件位置），向量正文不入词条。
- `sync_server.py` 在手机推 dirty 之后顺手 `export` 一次进 vault（能定位到 vault 时才做）。
- 新增 `hermes/skills/lingjindu/scripts/facevault.py`（db ↔ vault 的共享转换层，stdlib-only）。

### Changed — 手机人脸同步改为全量覆盖（手机端）

- `App.kt` 同步请求 `since` 恒 0（`library_revision` 是每个库自己的计数、跨主机不可比 → 增量会漏拉/重复拉）；
  `Db.faceApplySync(..., full=true)` 先清空本地 `face_person` / `face_template` 再按电脑端结果落库；
  `faceEnroll` 新建人物时 person_id 用名字，并支持按 person_id 查同名。
- 真机验证（0.6.2）：手机推 16 个本地新人 → 电脑库 4 人 → 20 人 → export 20 个目录 → 回推全量后手机 20 人 / 31 模板、
  dirty 清零、无 hex id 残留；修了「6 个 wiki 无词条的人 export 按名建目录、import 出重复人（dupes=6）」的 bug。

## [v0.6.0] — 2026-12-18

两端都 bump：手机端 `versionName` `0.5.7` → `0.6.0`，`versionCode` 13 → 15；眼镜端 `versionName` `0.4.5` → `0.5.10`，`versionCode` 11 → 13。协议新增 1 帧（29 `T_AGENT_CHANGED`）——**两端一起更新**才能得到「手机切 agent 眼镜立刻跟随」；旧眼镜端忽略新帧不影响其它功能。

### Added — 手机切智能体，眼镜端立刻跟随（两端）

- 新增协议帧 `T_AGENT_CHANGED = 29`（手机 → 眼镜，载荷 `{agent, model}`）。
  手机端 `activateAgent()` 在重连握手**之前**发这一帧，眼镜端收到立即清空 chat 窗口、
  重拉新 agent 的最新一页、更新当前 agent 名与模型（不再等蓝牙重连握手「间接」察觉）。
- 眼镜端 `MainActivity` 新增 `onAgentChanged` 回调；`Link.kt` 新增 `onAgentChanged` 参数与分发。
- 保留原来的重连握手路径（仍然会带来 agent 名 / 模型），两者不会重复清窗。

### Fixed — 若干已知缺陷（两端）

- **手机 chat 页新消息不再自动滚到底**：原 `atBottom = !listState.canScrollBackward` 在 reverseLayout 列表新行插到 index 0 时会被 LazyColumn 的首项锚定（index 0→1）误判成「不在页底」→ 永远不滚。
  改为 `followBottom`：只在用户自己滚动（`isScrollInProgress` 且非程序滚动）时更新是否贴底；新行到来时若贴底 → `animateScrollToItem(0)`。行为：在页底就看最新，翻上去就不打扰。
- **眼镜停在 home 页时，手机收到新消息会把眼镜拽到 chat 页**：`MainActivity` 的 `onText` / `onImage` 里去掉两处无条件的 `page = "chat"`；home 页的「最后对话 / 上一个问题」本来就从 `lines` 重算，会自动刷新。
  （眼镜自己发语音/拍照本来就在 `onDone` / `faceCapture` 里设 `page = "chat"`，不受影响。）
- **眼镜 home 插上电源电量不显示「充电中」**：原判定只认 `EXTRA_PLUGGED != 0` 且 15s 轮询；
  改为 `plugged != 0 || status == CHARGING(2) || status == FULL(5)`（Rokid 上 plugged 可能恒为 0），
  电量百分比优先用 sticky 的 `EXTRA_LEVEL/EXTRA_SCALE`，并改为**事件驱动**（`DisposableEffect` + `ContextCompat.registerReceiver` 监听 `ACTION_BATTERY_CHANGED` / `ACTION_POWER_CONNECTED` / `ACTION_POWER_DISCONNECTED`）+ 30s 兜底轮询。
- **`run.failed` / `run.interrupted` 不再被静默吞掉（手机端）**：`Net.runEvents` 此前把
  `run.failed` / `run.interrupted` 和 `run.cancelled` 一视同仁当 cancelled，不落库、不提示、不推眼镜。
  现在区分：`run.cancelled` 仍静默（主动停掉）；`run.failed` / `run.interrupted` 带错误文案
  （`error` / `turn_exit_reason`）落库成 error 消息并推眼镜（伴随的 `output` 兜底文案若有不丢）。
- **停掉的一轮过程行显示「已取消」（手机端）**：被新消息顶掉 / 切模型停 run 的那一轮，原来会在用户消息下
  留一行静态的「思考中…… Ns」。现在 `Db.cancelRunSteps(runId)` 把该轮步骤只留第一条并标成 `cancelled`，
  UI 显示「已取消」（`progress.cancelled`）。
- **手机切换会话，眼镜端同步跟随（手机端）**：会话列表点选会话 / 新建会话 / 删除当前会话时也发
  `T_SESSION_CHANGED`（原来只有眼镜本地指令「新会话」会发）→ 眼镜清空 chat 窗口并重拉当前会话历史。

### Changed — 手机 chat 页在飞时切换模型 → 直接放弃在飞请求（手机端）

- `setAgentModel()` 在 `activeRunId` 非空时复用「方案 A」：`Net.runStop` + `sendGen++` +
  `sending=false` + 清流式草稿 + `progress=idle` + toast「已停掉上一条指令」。
  眼镜端设置页切模型（`T_SET_MODEL`）走同一个 `setAgentModel`，同样生效。

### Added — 审批 / 澄清卡片（手机端 chat 页）

- `Net.runEvents` 新增 `approval.request` / `clarify.request` / `approval.settled` / `clarify.settled` 事件回调；
  收到请求在 chat 消息流里插一条 `role = approval|clarify` 的消息（content = JSON：`pid`、`gen`、`run`、`base`、
  `command`、`description`、`choices` / `question`、`choices`、`multi`、`status`），**落 chat 数据库便于审计**。
- **审批卡片**：pending 时边框呼吸 + 轻微缩放动画；显示 description / command；底部 4 个按钮
  **单次 / 本会话 / 永久 / 拒绝**（按事件 `choices` 裁剪，只有服务端允许的才出现），对应 `once/session/always/deny`；
  点了发 `POST /v1/runs/{id}/approval`（`{request_id, execution_generation, choice}`），
  完成后卡片变样：允许 = 绿色边框 +「已允许：单次」，拒绝 = 红色边框 +「已拒绝」，超时/失效 = 灰边框「已失效」。
- **澄清卡片**：显示 question，每个选项独占一行按钮（不缩字，自动换行完整显示），
  下方单行输入框可填其它回复；底部「取消」（等效空回复 `answer=""`）/「发送」（输入框有字优先，否则用选中项），
  发 `POST /v1/runs/{id}/clarify`；完成后显示「已回答：xxx」或「已取消」。
- 一轮结束（正常/取消/失败）或收到 `*.settled` 时，仍挂着的卡片标「已失效」。
- 澄清卡片完成后保留**完整问题 + 完整回答**（回答单独一行显示）。
- **眼镜端同步显示**：收到审批/澄清请求时眼镜 chat 显示一行「请在手机上审批 / 请在手机上澄清」；手机答完/失效后用同一消息 id 把该行更新成结果（已允许：单次 / 已拒绝 / 已失效 / 已回答：xxx / 已取消），眼镜拉历史也走同一文案。
- shortcut: `multi_select` 按单选处理（clarify 答案当单个字符串），真有多选场景再做。

### Known — 仍待做

- 审批/澄清卡片真机验证用的是注入卡片 + mock 端点（真实 Hermes clarify 工具 / 审批策略没真触发过）；v0.6.0 其余项目已在真机过。

## [v0.5.7] — 2026-12-18

两端都 bump：手机端 `versionName` `0.4.7` → `0.5.7`，`versionCode` 12 → 13；眼镜端 `versionName` `0.3.5` → `0.4.5`，`versionCode` 10 → 11。协议新增 2 帧（27/28）——**新功能要两端一起更新**（旧眼镜端不认识新帧，功能不坏，只是看不到提示卡片）。

### Added — 本地指令：说「指令」就能控制眼镜，不惊动 agent（两端）

对着眼镜说「**指令**，切换智能体，小裤裤」「**指令**，新会话」「**指令**，人脸识别」，手机端本地执行，
**不上报 api server、不写入 agent 会话历史**，眼镜端直接看到效果（智能体已换 / 窗口已清 / 缩略图与识别结果已回显）。

- 只对**眼镜端**输入生效（判定在眼镜语音链路：眼镜 WAV → 手机本地 ASR → 文本先过本地指令解析）；
  手机自己打的字照常当普通对话发给 agent。
- 命令表三条，中英同权、可混用：**切换智能体 / switch agent / change agent**、**新会话 / 新对话 / new session**、
  **人脸识别 / 识别人脸 / face recognition / face search**。分隔符宽容（逗号空格冒号可有可无）。
- 命令词没注册（如「指令，帮我泡杯茶」）→ 报「未知指令」并列出可用命令，**同样不上报 api server**。
- 成功不打扰（不弹提示）；**只有出错才提示**：手机 toast 跟随界面语言，眼镜端弹一张覆盖整体 UI 的圆角矩形卡片
  （最宽 80vw、文字居中、避开安全区，**3 秒自动消失**，双击镜腿立即关闭；显示期间双击只关卡片、不执行原双击动作）。

### Added — 拼音容错：ASR 的同音字不再让命令失效（手机端）

ASR 常把名字和命令转成同音错字（胖橘→胖桔、老蒋→老将、二皮脸→二皮连、指令→指灵、切换智能体→切換智能體）。
现在命令词与智能体名都会额外按**无声调拼音**比对（用 Android 自带 `android.icu.text.Transliterator`，不引第三方依赖）。

- 智能体名匹配顺序：**精确匹配优先**（重名取第一个）→ **拼音唯一命中才切** → **多个命中报错并列出候选，不瞎切**。
- 也认简称（说「胖橘」能命中「希望胖橘」）。
- 前缀拼音容错**要求后面能接上已知命令词**，所以「纸灵是什么」这类日常话照常当普通对话，不会被误判成指令。
- App 启动时跑一次自检（失败只记 log，不崩）。

### Changed — 协议

- `T_NOTICE = 27`（手机→眼镜）：错误提示卡片文字。
- `T_SESSION_CHANGED = 28`（手机→眼镜）：当前会话变了 → 眼镜清空 chat 窗口并重拉历史
  （手机端发起的新会话此前不会同步到眼镜）。

## [v0.4.7] — 2026-12-17

两端都 bump：手机端 `versionName` `0.3.2` → `0.4.7`，`versionCode` 11 → 12；眼镜端 `versionName` `0.3.0` → `0.3.5`，`versionCode` 9 → 10。协议新增 2 帧（25/26），`T_TEXT_ME` / `T_HISTORY` 带附件文件名；手机 DB 升到 v10——**两端要一起更新**。

### Added — 聊天附件与预览（两端）

- **手机 chat 输入框上方附件按钮排**：图片 / 相机 / 附件（仅在设置页配了网盘后出现），支持多选；待发列表一行一个
  （缩略图或格式图标 + 文件名 + 大小 + 右侧删除 X）；图片走 `image_url` data URL 随消息发。
- **聊天记录里的附件消息两端都显示预览**：图片显示缩略图（眼镜仍为单绿灰度小图）；其它文件（含视频）显示一行
  「格式图标 文件名」，超长省略。图标来自蒋老师提供的 iconfont（`res/font/iconfont.ttf`，两端 `FileGlyph.kt` 同一套
  扩展名映射，80+ 扩展名，未知用通用图标）。
- **手机端发的消息（文字/图片/文件）与 agent 回复实时推到眼镜 chat**（此前只有眼镜发起的那一轮才双向同步）。
- 修掉用户发图片气泡一直显示「识别中」遮罩的问题（只有 `faceTask` 非空才显示）。

### Added — 文件留副本、点开查看、计入占用（手机端）

- 用户发出的非图片文件在手机留一份本地副本：`filesDir/face_img/a<msgId>_<i>_<原名>`；`message.attach`（DB v9）存 `[{n,p,b}]`。
- 点聊天气泡里的文件行，用系统默认对应格式 App 打开（FileProvider + `MimeTypeMap`）。
- 删会话 / 清该 agent 会话 / 清全部会话 / 清历史时连同 `a<id>_*` 副本一起删。
- DB v10 新增 `message.att_bytes`，4 处磁盘占用统计（会话列表、agent 卡片、设置页、agent stats）都计入附件副本字节数。

### Added — 网盘暂存与 agent 回传媒体（手机端 + skill）

- 设置页新增「网盘暂存空间」卡：说明 +「扫码授权」（码格式 `LJD-NETDISK:1|feishu|<app_id>|<app_secret>`），
  验证通过后显示「飞书网盘 yyyy.mm.dd 授权 [移除]」；凭据存 DataStore，首次授权自动建 `cj-lingjindu-temp` 目录。
- 发送带附件时上传飞书云盘，消息文本追加 `[附件] <文件名>|feishu:<file_token>`；agent 侧 skill `lingjindu` 升 2.2.0，
  新增 `scripts/gen-netdisk-qr.py`、`scripts/netdisk.py`（qr / pull / upload / upload-media 含 ffmpeg 抽帧），同步到 6 个 profile；
  SKILL.md 明确「看到标记先跑 `netdisk.py pull`」。实测上传→pull→字节一致→云盘删件闭环通过。
- 手机端解析 agent 回复里的 `[媒体]` 标记 → 飞书下载（视频同时抽首帧缩略图）→ 落库（DB v8 `media_kind` / `media_path`）
  → 删云盘文件 → 缩略图推眼镜（视频叠播放三角）；手机端视频/图片气泡可点开系统播放器/放大，音频显示播放按钮。
  **这条链路只通过编译，未实跑真实 agent 回传媒体。**

### Added — 眼镜端 home 状态（本机）

- 右上角新增**横放电池图标**（阳极小凸起在左，按本机电量百分比填充，`BatteryManager` 15s 刷新）；充电（`EXTRA_PLUGGED != 0`）时
  电量条压暗到 35% 并在电池里画亮绿闪电。
- 电池下方新增**手机卡信号强度**：4 根竖柱从左到右由矮到高，总宽 24dp 与电池一致，顶部/底部与日期/时间对齐；
  手机连上后立即推一次 `T_SIGNAL`，之后每 15s 推一次（手机端 `cellSignalLevel` 取当前激活数据卡，未授 `READ_PHONE_STATE` 按 0 格）；
  手机端 AndroidManifest 新增 `READ_PHONE_STATE`。

### Added — 聊天体验（两端）

- 手机 chat nav 左侧新增切换图标 + 珊瑚色 agent 名，点开弹出已注册 agent 列表切换；nav 模型名整行可点弹模型选择。
- 两端 chat 过程行折叠：手机端有步骤的回合显示「请求耗时 Ns 展开/收起」，点开看逐条步骤（思考中… / 调用工具：xxx）；
  折叠时保持底部锚定，不在底部不自动滚；过程行/流式草稿出现时自动上滚。
- 手机 chat 气泡文字可长按选中复制（`SelectionContainer`）。
- 眼镜端新增 `T_DEL_MSG=25` 接收、按 id 删行删图、删除时视口锚定不拉到底。
- 人脸未入库：手机图下新增「放弃」按钮（删消息+删图+通知眼镜删行），设置页人脸卡显示「未标识人脸：N 条」+「清空未标识人脸信息」。
- 眼镜 home「问」那行上方加 10dp 间距。

### Changed — 协议

- `T_DEL_MSG=25`（手机→眼镜：`{id}` 删指定消息）、`T_SIGNAL=26`（手机→眼镜：`{level:0..4}` 手机卡信号格数）。
- `T_TEXT_ME` 载荷加 `files`（非图片附件文件名数组）；`T_HISTORY` 每项第 7 位为 files 数组；`T_IMAGE` 带 `kind`（image/video）。

## [v0.3.2] — 2026-12-16

两端都 bump：手机端 `versionName` `0.2.2` → `0.3.2`，`versionCode` 10 → 11；眼镜端 `versionName` `0.2.0` → `0.3.0`，`versionCode` 8 → 9。协议新增 3 帧（22/23/24，HELLO 带 `model`）——**两端要一起更新**，旧眼镜会忽略未知帧（模型功能不可用），旧手机不推模型。

### Added — 模型选择（手机端）

- **每个智能体各自指定大语言模型**：智能体卡片长按菜单新增「指定大语言模型」（5 项菜单）；弹窗实时拉该 agent 的
  `GET /p/<profile>/api/model/options`，只取 `is_current` 的 provider、只留模型名、按名字含 `embedding` 排除向量模型；
  首项「智能体默认」（= 不传 `model`，走 profile 默认），当前选中项标「当前」，拉取中 / 失败各有提示。
  选择落 `agent.model`（DB v6 → v7，`ALTER TABLE agent ADD COLUMN model`）。
- **智能体卡片**「内网 / 外网」下面新增一行 `模型 xxxx`（未指定显示「智能体默认」）。
- **chat 页顶部**：nav 栏高度不变，右侧改为两行（与 ctx 同款小图小字、都右对齐、相对 nav 栏上下居中）——
  上行模型图标 + 当前模型名（过长省略号留空，图标 `Ic.model` = 蒋老师给的多子路径 SVG），下行 sending + 上下文 token。
- **每轮请求都带该智能体的 `model`**（`/v1/runs` 与回退的 `/v1/chat/completions` 都带；空 = 不传）；人脸库同步的协议词、
  配对自我介绍也沿用该 agent 的模型。上游拒绝（403 / malformed / 余额等）直接报错，不回落默认。

### Added — 模型选择（眼镜端）

- **home 页**「当前 AGENT」下面新增一行 `当前使用模型`（纯文字；未指定显示「智能体默认」）。
- **设置页**「当前智能体」下方新增「当前模型」（第 4 项，主列表 6 → 7 项）：模型清单由手机同步（= 当前激活智能体的清单），
  首项「智能体默认」；选中即设置**当前激活智能体**的模型（与手机端该 agent 的选择是同一份）。
- **模型列表子页**：镜腿逐项滑动时列表跟着滚（选中项固定在屏内第 4 行附近）；选中的长模型名（未确认前）**横向滚动看全名**
  （约 40px/s 滚到末尾 → 停 2s → 回起点重滚；不溢出则不动），当前项标「当前」。
- 手机连上眼镜、手机改模型、眼镜切 agent 重握手后都会推一份「清单 + 当前值」。

### Added — 协议

- `T_MODEL_LIST_REQ=22`（眼镜→手机：要模型清单）、`T_MODEL_LIST=23`（手机→眼镜：`{models, current}`）、
  `T_SET_MODEL=24`（眼镜→手机：设模型，空 = 智能体默认）；`HELLO` 新增 `model` 字段（当前激活智能体的模型）。

## [v0.2.2] — 2026-12-16

仅手机端：`versionName` `0.2.1` → `0.2.2`，`versionCode` 9 → 10。眼镜端不动（仍 `0.2.0` / 8），协议未变，可混装。

### Added — 手机端

- **chat 页文字输入面板**：chat 页**单击中间大圆钮**展开（长按仍是录音）——底部全宽贴底面板，内含固定 6 行高输入框
  （字号 14u / 行高 1.45，总高 145.8u，左右缩进 14u，圆角 12u、底色 `--control`），占位符「输入消息… / Type a message…」；
  圆钮图标变成**纸飞机发送**（蒋老师 SVG → `Ic.send`），输入为空时圆钮用不透明暗色 `--accent-off`（不用整体透明度，避免透背景）且不发送。
  发送走与语音同一条发送路径（无当前 session 时新建 `sess-YYYYMMDD-HHmmss`）。
- **草稿不丢**：输入后 500ms 防抖写入 DataStore（`Prefs.chatDraft`），收起 / 切页立即落盘，发送后清空并删 key，再次展开自动回填；
  点面板外任意处、点其它 tab、发送后或切页都会收起面板。
- **面板几何**：激活态面板左右下贴边（顶部圆角 16u），tab 行高 60u（图标 40u 居中，与圆钮中心对齐），圆钮距底 20u 且完全包在面板内，
  输入框与圆钮顶间距 10u，面板总高 247.8u（+ 系统安全区）；消息列表底部避让相应增加（约 +178u）。
  **打开/关闭无动画**（瞬时切换）。

### Changed — 手机端

- **展开面板时禁用长按录音**与其它底部动作；底部安全区改走 `WindowInsets.navigationBars ∪ WindowInsets.ime` 的 `windowInsetsPadding`，
  修掉键盘弹起时「`imePadding` 之外又叠一层导航条 inset」导致底部多出约 18u 的问题。

## [v0.2.1] — 2026-12-16

仅手机端：`versionName` `0.2.0` → `0.2.1`，`versionCode` 8 → 9。眼镜端不动（仍 `0.2.0` / 8），协议未变，可混装。

### Changed — 手机端

- **「识别」来源菜单重做**：原来的文字弹窗（标题「选择图片来源」+ 取消键）换成**橘色主色圆角图标面板**——无标题、无取消键，
  按钮只画图标，从上到下依次是**相机 / 相册 / 眼镜**（图标用蒋老师给的 SVG，`Icons.kt` 新增 `camera` / `album` / `glasses`；删掉 `FaceMenuRow` 与 `face.pickTitle` 文案）。
  面板按 nav「识别」按钮的窗口坐标定位，**最下面「眼镜」按钮正好盖住它**（手指不用动，再点一下就是眼镜拍照）；眼镜未连接时眼镜图标置灰。
- **菜单细节**：三个按钮之间各一条 1u 白色 28% 分割线；弹出/收起带淡入 + 缩放动画（140~160ms，原点在底部中心，从「眼镜」按钮处向上展开；`MutableTransitionState` + `AnimatedVisibility`，退出动画播完才卸载 `Popup`）。
- **chat 页人脸结果行**：改成紫色主色（`--accent3`）圆角矩形底 + 白字（12sp Medium）；命中姓名 / 未检测到人脸 / 识别失败 / 「人脸入库」按钮统一成这一种块。

## [v0.2.0] — 2026-12-16

两端 `versionName` 统一为 `0.2.0`，`versionCode` 各自到 8（眼镜 7 → 8，手机此前已是 8）。

### Added — 手机端

- **拍照识人（人脸识别）**：底部导航改为 5 格（智能体 / 占位 / 中间话筒圆钮 / 识别 / 设置；四个图标用设计稿 SVG 路径进 `Icons.kt`）。点「识别」——
  人脸识别模型未下载时先提示下载（`ghostface_fp32.onnx`，16.2MB，ModelScope 优先 / GitHub 兜底，可取消、可删除）；
  已下载则三选一来源：眼镜拍照（仅眼镜已连接可选）/ 手机相机 / 从相册选择。
  - 本地管线：ML Kit 人脸检测（bundled，最大脸 + 5 点关键点）→ 5 点 Umeyama 对齐 112×112 → ONNX Runtime 跑 `ghostface_fp32.onnx`（512 维 L2 归一化）。
  - 图片进 chat 成用户气泡（最大 50vw、2px 内边距、圆角、点击全屏放大），识别中叠 0.5 透明度遮罩 +「识别中」，完成后图片下方显示结果。
  - SQLite v5：`message` 加 `img_path / img_bytes / face_task / face_result`（图片落 `filesDir/face_img/`，字节数计入磁盘占用与各处清理）；设置页新增「人脸识别模型」卡（已下载/未下载 + 下载进度/删除）。
- **手机本地人脸库（SQLite v6）**：新增表 `face_person` / `face_template`（带 dirty 标记与 revision，电脑端为真源）。
  识别时与本地库模板逐个算 cos 取最大值（阈值 0.25，比电脑端 0.275 放宽一档以抵消手机 ML Kit 与电脑 SCRFD 对齐差）→ 命中在图片下方显示姓名；
  未录入（`face.unknown`）不再显示「未录入」文字，改为图片下方「人脸入库」按钮 → 弹窗「人名」（单行）+「备注」（多行，默认约 5 行高、最多 10 行，选填）→「放弃 / 确认」→ 写入本地库（同名追加模板、cos ≥ 0.80 判重复不收、每人最多 10 个模板），结果随即改成姓名。
- **设置页「人脸识别模型」卡加同步区**：显示「上次同步」（仅同步成功后写，没同步过显示「尚未同步」）、「本地库人数」（按 `person_id` 去重）与「同步人脸库」按钮；
  同步中按钮 disable 并显示转圈 +「正在同步…」，后台执行不阻断其它操作。流程：同一 Wi-Fi 下先探内网 `/health`，不通则提示需同一 Wi-Fi；
  通了就给当前 agent 发固定消息「开始人脸库同步」→ 解析其回复里的 `{"sync":{"ready":true,"host":…,"port":…}}` → 带 `API_SERVER_KEY` POST `http://host:port/sync`（上传本地 dirty + 按 `since` 拉增量）→ 写回本地库。
- **设置页首卡「连接智能体方式」**：分段「自动 / 仅局域网 / 仅外网」+ 一行说明。「自动」= 原逻辑（探活内网、内网优先、外网兜底）；
  选「仅局域网」或「仅外网」时只尝试选定地址（该 agent 只注册了一种地址时自动回落「自动」逻辑）。配置存 DataStore，切换时清选路缓存。

### Added — 眼镜端

- **静默拍照回传手机**：新帧 `T_TAKE_PHOTO = 18`（手机 → 眼镜，带 requestId）、`T_PHOTO = 19`（眼镜 → 手机，JPEG 字节）。
  眼镜端接 CameraX（自定义 `CameraSelector`，因为眼镜相机不上报 `LENS_FACING`）+ `foregroundServiceType="camera"` 常驻前台服务（`CaptureService` / `SilentPhoto`），
  屏幕熄灭/后台时也能拍；`AndroidManifest` 补 `CAMERA` 权限（安装后首次需授权或 `pm grant`）。
- **chat 页缩略图**：新帧 `T_IMAGE = 20`（手机 → 眼镜，`{id, ts, img}` base64 灰度小图）；`T_HISTORY` 每行加第 5 项 `img`；
  眼镜端按「亮度 → 绿色 alpha」叠 `0xFF8CFFB0` 绘制（`filesDir/chat_img/`，SharedPreferences 只存文件名）。
- **5 页状态机与交互改版**：`home / chat / settings / tools / face` 五页。**home 单击改为进 chat**（录音入口挪到 chat 单击），
  **home 后滑进小工具页 tools**（原先后滑是 chat），前滑仍进 settings；home 底部操作说明同步改。
- **tools（小工具）页**：竖排每行 `图标 名称`，**选中项固定在安全区正中**，其余项按离中心距离逐级缩小并变暗（伪 3D；不反白：选中亮绿、未选中暗绿）；
  前滑选中项上移、后滑下移、单击进入、**双击回 home**。首个工具「人脸识别或录入」，图标用手机端同一份人脸识别 SVG（眼镜端新增 `Icons.kt`）。
- **face（人脸识别拍照）页**：屏幕中央静态对焦框（四角括号）+ 底部两行 `单击拍照识别` / `双击返回`；**不做相机预览**（镜片本身透明）。
  单击 → `SilentPhoto` 拍一张（最长边 1280 / JPEG q80，不裁剪）→ `T_PHOTO` 发手机 → **拍完自动切 chat 页**；未连手机停留本页提示 `需连接手机`；**双击回 tools**。
- **人脸识别结果回显到眼镜**：新帧 `T_FACE = 21`（手机 → 眼镜，`{id, result}`），`T_HISTORY` 每行加第 6 项 `face`。
  chat 图片缩略图下方显示一行结果：命中显示姓名（亮绿）、`face.unknown` 显示小字 `可在手机端录入`、`未检测到人脸`、`识别失败`；
  **home「最后对话」**在最后一条是带图消息时显示 `人脸识别结果：XXX`（姓名 / 未录入 / 未检测到人脸 / 识别失败 / 识别中…）。
  手机端在识别完成（以及手机端「人脸入库」改名后）经 `T_FACE` 推给眼镜，历史重拉也带结果。

### Fixed — 眼镜端

- **眼镜拍的照片顺时针歪 90°**（眼镜缩略图与手机端成图都歪）：`SilentPhoto.compress` 用 `BitmapFactory.decodeFile` 重编码会把 CameraX
  写在临时文件 EXIF 里的旋转丢掉 → 现先读 `ExifInterface` 的 `TAG_ORIENTATION` 把像素转正后再缩放/压缩。
- **识别结果行被挤出视口**：`onImage` / `onFace` 让最后一条消息变高后 LazyColumn 不会自动再到底 → 若当前停在底部则重新滚到底。

### Added — Hermes skill（`hermes/skills/lingjindu/`）

- **电脑端人脸库（真源）**：新增 `scripts/face.py`（`check` / `init` / `enroll` / `list`）——SCRFD det_500m → 5 点对齐 112×112 → GhostFaceNets fp32，
  SQLite `face.db`（`person` / `template` / `meta`，`library_revision`）。数据落执行该 skill 的 agent workspace 下 `cj-lingjindu/`
  （`--root` > 环境变量 `CJ_LINGJINDU_DIR` > `<cwd>/cj-lingjindu`；同机多 profile 可共用一份）。`init` 幂等建 venv / 下模型（sha256 校验）/ 建库；
  `enroll` 支持 `--note`、`--pick N`（多脸照片按人脸框左边缘从左到右取第 N 张）、`--force`；同人 cos ≥ 0.80 判重复不收、命中他人 ≥ 0.275 报 `conflict_with_existing`；每人最多 10 个模板（超了删最旧）。
- **按需同步服务**：新增 `scripts/sync_server.py`（纯标准库，无需 venv python）：`--detach` 脱离会话后台启动临时 HTTP（`DETACHED_PROCESS`，系统分配空闲端口，
  无连接 30s / 最长 120s 自动退出，处理完一次成功 `POST /sync` 即退）；`POST /sync` 用本机 hermes `.env` 里的 `API_SERVER_KEY`（Bearer）鉴权，
  合并上传的 dirty 并按 `since` 下发增量（含墓碑 `deleted=1`、`merged` 改名映射）；agent 收到「开始人脸库同步」消息时按 skill 原样回传它打印的 `{"sync":{...}}` JSON。
- SKILL.md：description / When to Use 扩到人脸录入与同步，新增「人脸库同步」章节（命令、回执格式、协议、合并规则、坑）。

### Fixed — 手机端

- **ONNX Runtime 与 sherpa-onnx 的 `libonnxruntime.so` 冲突**（真机 `dlopen: cannot locate symbol "OrtGetApiBase"` → `face.error|model`）：
  取 Maven `onnxruntime-android:1.20.0` AAR 把 `.so` 改名成 `libortface.so` 重打包成本地 AAR（`phone/app/libs/ortface/`），两个运行时以不同 soname 共存（APK +17.5MB）。

## [v0.1.5] — 2026-12-15

两端 `versionName` 从 `0.1.4` 各升 0.0.1 到 `0.1.5`，`versionCode` 各自 +1（6 → 7）。

### Added — 眼镜端

- **home 页标题右侧日期时间**：标题行右侧加两行右对齐文字，上行为当前日期 `yyyy.mm.dd (星期几)`
  （10sp 暗绿），下行为当前时间 `HH:mm`（24 小时制，16sp 亮绿），每秒刷新；两行总高对齐左侧
  「灵津渡」标题字高（与 HTML 模拟器 `glasses/ui-emulator` 布局一致）。

### Changed — 眼镜端

- **安全区改为上 30px（20dp）/ 下 80px（53dp）**：home / chat / settings 三页同步（原为上 50px / 下 100px）。

## [v0.1.4] — 2026-12-15

两端 `versionName` 从 `0.1.3` 各升 0.0.1 到 `0.1.4`，`versionCode` 各自 +1（5 → 6）。

### Added — 手机端

- **过程进度显示与持久化（reasoning / tool 事件）**：手机 SQLite 升到 DB v4，新增 `step` 表
  （`session_id` / `run_id` / `user_msg_id` / `message_id` / `seq` / `kind` / `name` /
  `tool_call_id` / `duration_ms` / `ts`，不存 reasoning 原文、工具参数或结果）。`/v1/runs` 事件流里：
  - 客户端按 `runStart → 首个事件`、`tool.completed → 下一事件` 推断 reasoning 区间，记录耗时；
  - `tool.started` / `tool.completed` 记录工具调用与耗时（按 `tool_call_id` 配对）；
  - `message.delta` 逐段把回复流式显示在临时气泡里，完成后落为正式消息并把该 run 的步骤挂到 `message_id`；
  - 取消 / 失败的轮次保留步骤（`message_id=0`，显示在对应用户消息下方）。
  步骤行不加框、颜色稍暗、单行：`思考中…… 3s` / `调用工具：xxx`；切到别的会话再切回来，
  过程信息仍从 SQLite 重新加载显示，不会丢失。`Db` 的删会话 / 删 agent / 清缓存路径同步清理 `step`。
- **手机端对话页在等待时不再只转圈**：nav 栏的发送中动画之外，聊天流里直接显示当前步骤；
  切回正在跑的会话时 reasoning 行继续实时计时。

### Added — 眼镜端

- **运行进度阶段显示**：新增帧 `T_PROGRESS = 17`（手机 → 眼镜，只发阶段
  `thinking / tool / replying / idle`，不带 reasoning 文本或工具内容）；眼镜端 chat 页消息流尾部
  以暗色单行显示 `思考中…… 3s`（本地秒表计时）/ `调用工具` / `正在回复…`，收到回复、
  `idle`、断开或切会话时清空。

### Changed — 两端

- 手机端 UI 模拟器与眼镜端 UI 模拟器同步加入过程步骤演示（`?progress=1` 可直接播放）。

## [v0.1.3] — 2026-12-15

v0.1.1 之后的工作：两端 `versionName` 统一升到 `0.1.3`，`versionCode` 各自 +1（眼镜 4 → 5、手机 4 → 5）。

### Added — 手机端

- **发送链路改走 API server 的 `/v1/runs`**：`Net.runStart()` 提交一轮（服务端返回 202 Accepted）、
  `Net.runEvents()` 读 SSE 事件流（`message.delta` / `run.completed` / `run.cancelled`）直到拿到结果；
  `AppState.send()` 现在开一轮 run，而不是一次 `chat/completions`。
- **「新指令来了就丢掉上一轮」（方案 A）**：上一条还在跑时，`Net.runStop()` 调 `POST /v1/runs/{id}/stop`
  停掉它，旧那轮的事件流收到 `run.cancelled` → 不落库（这条 `send()` 返回 0），然后新开一轮；
  被停掉的那条 `send()` 回来时不再改状态、不写错误（`sendGen` 代次保护）。
- 临时调试入口：`adb shell am start -n com.youthimpacthub.lingjindu.mobile/.MainActivity --es debug_text "文本"`
  直接以文字走 `send()`（走新会话；`--es debug_keep 1` 留在当前会话）；为此 `MainActivity` 增加
  `onNewIntent`，manifest 增加 `launchMode="singleTop"`。
- **chat 页顶部显示当前会话上下文 token**：取最近一轮响应的 `usage.prompt_tokens`（runs 是 `run.completed.usage.input_tokens`，
  兼容退回 `chat/completions` 的 `usage.prompt_tokens`），存 `session.ctx_tokens`（DB v2→v3 迁移）；
  手机端 NavBar 右侧（按钮左边）显示 `上下文 17.3k`，空会话不显示；T_TEXT / T_HISTORY 载荷加 `ctx` 字段转发给眼镜。
- **可选的 ASR 标点模型（offlinePunctuation）**：设置页「识别模型」卡下方新增「标点符号模型」卡——说明用途，用户点「下载标点模型」
  才从 ModelScope（ranger810 镜像，CT-Transformer zh-en int8，约 72MB）下载到 `filesDir/punct/`；下载后默认启用，
  识别文本会过一遍 `OfflinePunctuation.addPunctuation` 再发出；卡上「启用/禁用」分段开关与「删除」：
  禁用立即 `Punctuator.release()` 从内存卸载引擎、不删模型，启用后台重新加载；删除 = 卸载 + 删文件回到未下载。
  没下载 / 禁用 / 出错都原样返回，不强制。
- **会话列表（手机端抽屉）**：每张会话卡右上角加单独「删除」按钮（删除前弹确认框；删的是当前会话则自动切到新会话），
  底部显示该会话当前总 ctx（`上下文 17.3k`）；眼镜端设置页「选择会话」列表每行也显示 `17k ctx · 共x条对话`。
- **手机端智能体长按菜单加「清除会话缓存」**：确认后删除该 agent 在本地 SQLite 的全部 session / message
  （保留 agent 信息）；若删的是当前激活 agent，chat 页自动切到新会话。
- **手机端设置页「关于」上方新增「会话缓存」卡**：「清除所有会话缓存」确认后删除本地全部 session / message
  （保留所有 agent），chat 页开始新会话。
- **手机端存储/上下文占用展示**：agent 卡片底部 API Key 行右侧显示该 agent 所有会话的总 ctx 与本地存储占用；
  会话卡右下角同时显示该会话 ctx 与存储占用；设置页「会话缓存」卡显示本地存储占用。
  （存储占用 = 消息内容 UTF-8 字节数，内联图片 data URL 文本也计入。）
- **手机端 chat 页中间大圆钮图标改为话筒**（非 chat 页保持原气泡图标）。
- **单次录音上限统一为 5 分钟**（手机端长按录音 / 眼镜端录音，自动停录与手动停录同一上限）；
  `Proto.MAX_PAYLOAD` 16MB → 24MB（5 分钟双声道 16k WAV = 19.2MB）。

### Fixed — 手机端

- `runStart` 把 202 当失败（只认 200/201）→ 手机一直静默退回旧的 `chat/completions`，`/v1/runs` 那条路
  其实从没真的走过。现在接受 2xx。
- 请求里 `model` 传空（用 profile 默认模型）：传 agent 名会被上游网关判 `model not authorized`（403），
  Hermes 那边显示成"API key 被拒 / Your request was not processed"。
- **切网后仍先打不可达的内网地址**：`registerDefaultNetworkCallback` 在 `onAvailable` / `onLost` 时清空
  探活缓存 `lanProbe`（改 `ConcurrentHashMap`）；`Net.health()` 单独用 2s connectTimeout（业务请求仍 8s）；
  manifest 加 `ACCESS_NETWORK_STATE`。

### Changed — 手机端

- 「发送中」动画挪到聊天页顶部智能体名字右侧（转圈短弧），页面底部原来那块独立的「发送中…」文字删掉。
- chat 页左上角标题由「对话」改为当前激活智能体的显示名（别名优先），右侧原来那份小号智能体名去掉（右侧只剩发送动画与上下文 token）。
- 眼镜端回屏按回复 id 判断（`replyId > 0` 才回屏），被后一条停掉的那条不再回屏（不再取 `messages.lastOrNull()`）。

### Fixed — 眼镜端

- **会话列表显示当前总 ctx**：`T_SESSION_LIST` 载荷每项加 `ctx`（会话 `ctx_tokens`），设置页「选择会话」每行显示 `17k ctx · 共x条对话`。
- **长语音（≥30s）录完后 app 莫名退出**：根因不是内存，是眼镜端主线程同步发 WAV
  （`MainActivity.onDone` → `Link.sendWav` → `Proto.write` 一次写 2.7MB，RFCOMM 实测 12~15s）
  超过 5s 输入超时被判 ANR（`dumpsys dropbox --print data_app_anr` 主线程栈即 `sendWav`）。
  `sendWav` 改为后台线程写、所有整帧写出用 `writeLock` 串行；录音结束立即切 chat 页，
  主线程不再被大帧阻塞。
- **聊天记录页永远不自动熄屏**：`applyKeepScreenOn()` 改为 `keepOn || page == "chat"`，与「保持长亮」开关
  无关；换页时 `LaunchedEffect(page, keepOn)` 重算标志。
- **chat 页顶部显示当前会话上下文 token**：agent 名右侧显示 `17k ctx`（来自手机随 T_TEXT / T_HISTORY 帧转发的 `ctx` 字段）；
  切会话 / 换 agent / 清空会话时归零。

## [v0.1.1] — 2026-12-14

> 本版**重新发布过一次**：切 agent 后 home / chat 记录不跟随的修复并入了 v0.1.1（App 版本号不变，
> `versionCode` 眼镜 3 → 4 / 手机 2 → 3），GitHub 上 `v0.1.1` 的 APK 资产已被新构建覆盖。

修两处「明明连着却用着别扭」：眼镜端 App 在前台会把系统息屏时间顶掉；手机端一息屏／切后台就被系统回收，眼镜连不上。

### Added — 眼镜端

- 设置页新增第 5 项「**保持长亮**」（主列表 5 → 6 项，配对项下移到第 6 项）：默认 **关** = 跟随系统息屏时间；
  选「开」才在 App 前台时加 `FLAG_KEEP_SCREEN_ON`。选择存 `SharedPreferences("settings").keepScreenOn`，
  切换后立即生效，不用重启 App。

### Changed — 眼镜端

- 去掉 `onCreate` 里**无条件**的 `FLAG_KEEP_SCREEN_ON` —— 之前它直接把系统息屏时间 override 成常亮，
  眼镜摘下来也不熄；现在改由上面这个开关控制。

### Fixed — 眼镜端

- **切换智能体后，home / chat 页还停在旧 agent 的聊天记录**：眼镜端原来只在**整个进程第一次握手**时向手机
  要一次历史（`askedFirstPage` 置位一次就不再要），而手机端切 agent 会重连重握手并切到新 agent 的会话 ——
  眼镜端却以为「历史已经要过了」，于是 chat 页的对话和 home 页的「最后对话」一直留着上一个 agent 的内容。
  现在眼镜端记住「当前 chat 窗口属于哪个 agent」（判据 = 握手帧里的 agent 名），**连上手机时只要 agent 名变了**
  就清空窗口并向手机重拉最新一页（20 条）；新 agent 还没有任何会话时手机回空页 —— 等价于**开始新会话**，
  下一句语音照旧自动建一个新会话。
- 切 agent 时顺带清掉设置页「选择会话」里旧 agent 的会话摘要与当前会话 id，避免误点到别的 agent 的会话。

### Fixed — 手机端

- **息屏／切后台后眼镜连不上**：`AppState`（持有 RFCOMM `Link`：数据通道 + 配对端口）从 Activity 的 `lazy`
  属性提升为**进程级单例** `AppState.of()`，Activity 销毁不再带走蓝牙链路。
- 新增 `LinkService` 前台服务（`foregroundServiceType="connectedDevice"` + `PARTIAL_WAKE_LOCK` + 常驻通知，
  `START_STICKY`）：进程保持前台优先级不被回收；有前台服务的 uid 在 Doze 里是 FGS 状态，网络不被掐断，
  所以息屏时「收 WAV → 本地 ASR → 问 agent → 回包上屏」整条链路仍然通。
- `AppState.init()` 改为幂等（`AtomicBoolean` + `CompletableDeferred`，后来的调用方等第一个跑完）：
  Activity 与前台服务共用同一份初始化，不会起两个配对端口、连两次。
- 首次启动按需申请 `BLUETOOTH_CONNECT`（API 31+）与 `POST_NOTIFICATIONS`（API 33+）；
  前者是 `connectedDevice` 类型前台服务的硬性前提，缺了 `startForeground` 会抛 `SecurityException`。
- 切换智能体时清掉「开始新会话」的待建标记（`newSessionPending`）：换 agent 直接落到新 agent 最近的那条会话，
  不会被上一次「开始新会话」的标记带偏。

### Changed — 手机端

- **锁定竖屏**：`MainActivity` 加 `android:screenOrientation="portrait"`，横屏不再重排布局。

### Changed — 配对二维码 skill（`hermes/skills/lingjindu/`）

- **多 profile 出码**：`gen-pair-qr.py --profile <name>` 只取该 profile **自己** `profiles/<name>/.env` 里的
  `API_SERVER_KEY`，缺 key 直接报错并给出生成命令 —— 不再回退根 `.env`（`/p/<profile>` 只认自己的 key，
  回退会安静地产出一张扫不通的码）。只有 default profile 用根 `.env`。
- SKILL.md 里的示例改成 `<Agent ID>` / `<内网地址>|<外网地址>` 占位，不再写死某一个 profile。

### 兼容性

- 帧协议仍是 **proto v3**，未改动。v0.1.0 与 v0.1.1 两端可混用（握手只校验 proto 版本，不看 App 版本号）。
- 本次重新发布只动了 `versionCode`（眼镜 3 → 4 / 手机 2 → 3），`versionName` 仍是 `0.1.1`；
  已装旧包的设备可以直接覆盖安装。

## [v0.1.0] — 2026-12-14

首个可用版本。眼镜端与手机端双原生 App 全部跑通，从「对着眼镜说话」到「agent 回话上屏」闭环成立。

### Added — 眼镜端原生 App（`glasses/`，包名 `com.youthimpacthub.lingjindu.rokid`）

- Kotlin + Compose 实现，**不依赖 Rokid SDK、不依赖 AIUI、不依赖 GMS**，侧载 APK 即可运行。
- 三个逻辑页：home / chat / settings。home 固定显示灵津渡标题、手机连接状态、当前 agent 与最后一段对话、
  底部常驻手势说明区；chat 页我说的右对齐、agent 说的左对齐，最新 7 条；settings 5 项
  （开始新会话 / 选择会话 / 当前智能体 / 自动停录 / 配对项）。
- 8 通道 `AudioRecord`（16kHz / `ChannelMask 0x6000FC`）实录，**本地 VAD** 三个坑全部规避：
  ① 阈值不写死，前 200ms 量噪底后取 `噪底 + 12dB`；② 连续有声 ≥200ms 才算开口，开口前不计静音时长；
  ③ 开口后才启动 2s 静音倒计时，咳嗽/关门声不会被当成「说完了」。
- 镜腿手势层（`Temple.kt`）：单击（起录 / 停录）、双击（返回 / 退出）、前滑 / 后滑（翻页 / 选项）。
  单击脉冲只认 `KeyEvent code=83`，滑动按**方向归类配对**（DOWN/RIGHT=前，UP/LEFT=后），
  一次物理滑动吐的是对角线一对方向键。
- 拦掉 Rokid 默认 AI 助手：`ACTION_AI_START` 是有序广播，实测 `abortBroadcast()` 拦得住，
  系统侧 `openAiAssistant` 零日志。
- 与手机端的 App 层握手（proto v3）：眼镜作 RFCOMM **server** 监听自定义 UUID，
  首次连接时由眼镜生成随机 token 随 HELLO_ACK 下发，两端各存一份，之后每次连接校验，不符即断开。
- 独立的**配对邀请通道**（`UUID_PAIR`，方向与数据通道相反：眼镜 client → 手机 server），
  只用来交换一次配对凭证；用于眼镜重装 APK / 丢 `pairing.xml` 后自救，不用开 adb。
- 对话本地缓存（`History.kt`，SharedPreferences）+ 向手机按 20 条一页拉更早历史，
  翻页游标用 message 表自增 id。

### Added — 手机端原生 App（`phone/`，包名 `com.youthimpacthub.lingjindu.mobile`）

- Kotlin + Compose 实现，Android 11+（minSdk 30），中英双语（`I18n.kt` 两套 key 同步维护）。
- 三个页签：对话 / 智能体 / 设置。首用态没有 agent 时，正中一个「添加智能体」按钮直接进扫码。
- **本地 ASR**：sherpa-onnx + Paraformer（中英粤三语，int8）。
  **模型不再捆在 APK 里** —— 首次启动从 ModelScope（优先）/ HuggingFace（兜底）下载到应用私有目录，
  支持断点续传（`.part` + HTTP Range），下载完成前语音功能禁用。APK 体积从 **304MB 降到 74MB**。
- 中心圆钮手势：长按录音松手直发；**上滑抬起**进待确认对话框（可改再发）；**下滑抬起**取消这次输入。
- 扫码绑定 agent：CameraX + ML Kit（bundled，不依赖 GMS），带手电筒与从相册选图；
  四步走完 —— 探活 → 取模型名 → 让 agent 自我介绍 → 落库。
- 扫到**已注册过的同一 Agent ID** 时先弹「是否覆盖」：覆盖只刷新地址/密钥/名称/自我介绍，
  **别名、说明、历史会话与消息全部保留**（本地 id 是 `session.agent_id` 的外键，换 id 等于把历史孤立）。
- SQLite（`lingjindu.db`，v2）：`agent` / `session` / `message` 三张表，存 agent 列表、会话与消息。
- **双地址（内网 + 外网）**：`base_lan` / `base_wan` 两列，扫码得到的第 1 个地址是内网、第 2 个是外网；
  发消息**内网优先、失败自动落外网**；选路探活只在发送时做一次、结果 10 分钟内复用（`PROBE_TTL_MS`），
  **不做定时轮询** —— 轮询带来的反复重连会让眼镜屏上的 agent 名与「未连接」狂闪。
- 眼镜设备管理：设置页下拉列 `getBondedDevices()`，手选 → HELLO 握手成功才落库；
  支持取消配对；眼镜 App 重启后自动用上次存的设备重连。
- agents 页长按卡片弹菜单（激活 / 设置 / 删除），菜单**贴在手指位置**（`positionInWindow` + `Popup`）。

### Added — Hermes Agent 侧 skill（`hermes/skills/lingjindu/`）

- 生成配对二维码：三行纯文本 payload —— `<Agent ID>` / `<内网地址>|<外网地址>` / `<API_SERVER_KEY>`。
- 地址探测顺序固定：先探 agent 的 api server 设置得到内网地址，再检测本机是否通过 frp 桥接了外网；
  两个地址**各做一次真实探活**，探不通的不写进 payload（一张带死地址的码会让手机多等一轮超时）。
- 出码后必须**解图回验**（`verify-pair-qr.py`）：用 zxingcpp 解 PNG、按手机端解析口径复刻、
  校验 base 以 `/p/<Agent ID>` 结尾；key 只报长度与 sha256 前 12 位指纹，**不报明文**。
- 仓库里**不放任何明文密钥**：key 只从本机 dotenv 读，生成的 PNG 扫完即删。

### Added — 文档

- 本 README（重写）：按新架构与实际使用顺序（蓝牙配对 → 装 skill → 出码 → 手机扫码 → 眼镜装 APK →
  开始用）组织，含三段链路说明、帧协议表、凭据规则、排障与已知限制。
- 本 CHANGELOG（新建）。
- `README-en.md` 与 `CHANGELOG-en.md`：英文版对应文档。
- `.github/workflows/ci.yml`：GitHub Actions —— 每次 push / PR 编译两端；打 `v*` tag 构建签名 release APK 并上传到 GitHub Release。

### Changed

- 架构整体重建：原 CXR-S 单端工程（`github/cj-rokid-glasses/`，包名 `com.xiaokuku.glasses`）
  废弃删除，改为双端原生工程（`github/cj-lingjindu/`），包名改为 `com.youthimpacthub.lingjindu.*`。
- 眼镜端「当前智能体」显示名改为 **`别名 (id)`**（手机侧用 `Agent.label` 拼好再下发，
  眼镜端零改动原样显示）；换 agent、改别名、扫码覆盖后手机都要重新握手刷新。
- 眼镜端 chat 页消息宽度上限取消 90% 限制，改为满屏（100%）。
- 眼镜端 chat 页双击改为两级语义：不在底部 → 先滚回最新；已在底部 → 回 home。
- HTTP 读超时 120s → **300s**：agent 跑多轮工具时回包常超 2 分钟，120s 会误报 timeout；
  屏上同时显示「发送中…」。
- 两端 `versionName` 统一 `0.1.0`，`versionCode` 只增不减（眼镜 2 / 手机 1）。
- App 图标改为工程根目录 `icon.png` 生成的 mipmap（不再用系统占位图）。

### Fixed

- 眼镜端 `onDestroy` 必须 `link.stop()` 关掉 RFCOMM server，否则 `finish()` 后同进程重开 App 时
  新 server 抢不到 SDP 记录，屏上永远「未连接」而手机 connect 却能成功。
- 手机端主动重连引入连接代次（`gen`）：被 interrupt 的旧 worker 报的 `InterruptedException` 不再当成真错误，
  消除了「无限 2.5s 重连循环」。
- 眼镜端 accept 循环改为常驻（`while(true){ accept(); Thread{handle(sock)}.start() }`）：
  同步处理会把 accept 线程占死，症状是「socket 能建但没人读」。
- 握手 ACK 必须先于任何业务帧写出：否则 client 读到的第一帧不是 ACK，握手必失败。
- 滑动配对按方向归类判定，修正了「前滑/后滑完全无反应」的真机 bug。
- 模型下载进度条分母统一按远端 `Content-Length` / `Content-Range` 算，
  不再混入本地已有文件大小导致的「进度提前 100%」。
- 手动跟随 302 重定向以保留 `Range` 头，否则断点续传失效（每次从头下）。

### Known Issues

- 眼镜端不联网，对外请求全部从手机走；眼镜与手机断链时只能显示本地缓存的对话。
- 眼镜屏 480×640 单绿、无触控焦点、不能滚动，一屏约 7 行；长回复会被截断。
- VAD 阈值依赖环境安静程度：眼镜若有 AGC，噪底会随环境漂，表现为「越吵越难停」；只在安静房间实测过。
- 识别结果没有标点。
- 眼镜上装过的应用卸不掉（Rokid 无卸载接口，只能恢复出厂）。
- 手机/眼镜 App 与当前交互会话共用同一个 session id，api_server 对同一 session 串行处理 →
  agent 单轮跑重活时后续请求会排队直到超时。已用「读超时 300s + 屏上发送中提示」缓解，
  根治（独立 session / agent 侧先回占位）属产品决策。
- 公共 wiki 词条 `wiki/物品/灵津渡.md` 记的是本裸机双端版（原名「小裤裤眼镜版」，2026-12-01 改名），
  与同名 AIUI 版是两套实现，别混。

[Unreleased]: https://github.com/Jiangcat8301/cj-lingjindu/compare/v0.6.2...HEAD
[v0.6.2]: https://github.com/Jiangcat8301/cj-lingjindu/compare/v0.6.0...v0.6.2
[v0.6.0]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.6.0
[v0.5.7]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.5.7
[v0.1.5]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.5
[v0.1.4]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.4
[v0.1.3]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.3
[v0.1.0]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.0
[v0.1.1]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.1