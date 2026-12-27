# mind —— 主动消息引擎（physio-town 里提取出来的常驻小系统）

一句话：给一个「人」装上 **器官 + 分泌物（生理）**、**孤独 / 委屈 / 期待 / 小脾气（情感）**、一个 **小世界（地点 + 日程 + 事件）**，再加一套说话决策。它一直跑，一条条往外吐事件。

睡觉也不是一刀切的「睡着」：里面有 90 分钟睡眠周期（深睡/浅睡/REM/做梦）、小概率噩梦惊醒、夜醒失眠、半小时后重新犯困，以及外向角色半夜纠结要不要给用户发消息（`sleep.js`，见下方「睡眠扰动」）。

也不是永远健康：会受寒、会感冒——3–5 天病程，流鼻涕/打喷嚏/咳嗽/发烧/没力气，自己在家找药吃、自动改去「在家养病」，被用户关心会好得快一点（`illness.js`，见下方「疾病层」）。

**职责边界**：

- 系统**不说台词**。主动事件只给「**动机**（现在想说话 + 有多想 + 为什么）+ **自身状态**」，说什么由调用方自己生成。
- 系统**不画画面**。小世界现在只以数据 + 事件的形式存在（去哪、干什么、多久、能不能回消息），以后接 2D 地图直接用 `world.js` 里的数据。
- 用户发消息时先过闸门并回 `canReply`：**`false` 表示当前活动不能回**（睡觉 / 上课 / 自习 / 开黑 / 锻炼 / 午休 / 写作业），调用方别回；消息记下来，活动结束后以 `deferred_reply` 动机补回。

零第三方依赖，只要 Node ≥ 22。

```
physio-town/
├─ start-mind.bat / start-mind.ps1
└─ mind/
   ├─ daemon.js      # 主进程：tick / 说话决策 / 回复闸门 / 小世界执行器 / HTTP / 事件 / 存档
   ├─ emotion.js     # 情感层：孤独 安全感 委屈 期待 小脾气 愉悦 + 事件评价
   ├─ motive.js      # 动机描述：reason → motive 文字 + urgency（不生成台词）
   ├─ world.js       # 小世界：PLACES 地点/物品、ACTIVITIES 活动、天气联动、效果
   ├─ calendar.js    # 日历：日期/年份/星期/季节/天气（按日期确定性生成）
   ├─ planner.js     # 自主决定下一件事：硬锚点（睡觉+上课）+ 候选活动效用打分 + 随机时长
   ├─ directives.js  # 紧急悬挂/事件插入：指令结构体的校验与解释（action → 活动、delayMin、ttlMin）
├─ semantics.js   # 语义判定（用户这句话什么意思）：夸/骂/敷衍…结构体的校验与解释 → 对情绪/激素的加减
   ├─ overlays.js    # 副事件（事件叠加）：刷手机/看小说/看动漫/看电视，允许规则、随机挑选、收益结算
   ├─ sleep.js       # 睡眠扰动：睡眠周期/梦/噩梦惊醒/夜醒失眠/重新犯困/半夜纠结发消息
   ├─ illness.js     # 疾病层：感冒（受寒暴露/免疫/每晚判定/病程/症状/发烧/吃药/被关心/康复）
   ├─ brief.js       # 说话任务书（mind.say.v1）：把 proactive 事件翻译成给大模型的定性 brief
   ├─ journal.js     # 人物日志（mind.journal.v1）：按天记 timeline / overlays / events / meta → out/journal/YYYY-MM-DD.json
   ├─ recall.js      # 记忆查询（mind.recall.v1）：查询结构体 → 查 journal → 事实卡（「今天早上 6 点在干嘛」）
   ├─ lifecheck.js   # 生活规律检查：读 out/events.jsonl，按天查睡眠/三餐/深夜活动/挨饿间隔（--ff 快进后用）
   ├─ physio-core.js # 生理层（12 种分泌物 + 器官 → 饿/渴/困/压力）
   ├─ persona.js     # 人设旋钮：外向度/敏感度/表达欲 → 主动消息频率参数；5 个预设
   ├─ profile.js     # 角色档案（身份层）：DeepSeek AI 男 / 豆包 AI 女；属性 + 女性生理期（按日期算）
   ├─ config.json    # 角色档案 profile + 与人设无关的键（人设默认跟档案走：豆包=外向、DeepSeek=高冷；其余参数由 persona.js 推导，可在顶层手写覆盖）
   ├─ run.ps1
   └─ out/           # events.jsonl（事件流）、mind-state.json（存档）、journal/YYYY-MM-DD.json（人物日志）
```

---

## 怎么跑

```powershell
.\start-mind.bat                                   # 真实时间 1:1
.\mind\run.ps1 -Scale 300                          # 倍速调试：1 现实秒 = 5 分钟心智时间
.\mind\run.ps1 -Reset                              # 清空存档重来
.\mind\run.ps1 -Json                               # stdout 只吐 JSON 行
node mind\daemon.js --clock=10:00 --weekday=3      # 全新开始时定到周三 10:00（--weekday：0=周日…6=周六）
node mind\daemon.js --clock=13:50 --date=2026-12-25   # 全新开始时指定日期（决定星期/季节/天气，级联生效）
node mind\daemon.js --clock=13:50 --date=2026-12-19 --weather=rain   # 强制天气：snow/rain/storm/sunny/cloudy/overcast/fog
.\mind\run.ps1 -Persona 外向                        # 切人设：高冷/内向/中性/外向/黏人（或 aloof/introvert/neutral/extrovert/clingy）
node mind\daemon.js --persona=extrovert --scale=300 # 同上，命令行写法（优先级最高，覆盖 config.json 的人设）
.\mind\run.ps1 -Profile deepseek                    # 切角色档案：deepseek（DeepSeek AI，男）/ doubao（豆包 AI，女，默认）
node mind\daemon.js --profile=豆包                  # 也认中文名；档案不存进存档，换启动参数立刻生效
```

- **事件**：终端中文可读 + `mind\out\events.jsonl`（每行一个 JSON）。
- **扮演用户**：终端敲字，或 `POST http://127.0.0.1:5789/user {"text":"..."}`。
- **状态**：`GET /status`（顶层 `canReply` / `replyBlock`、`health`、`snapshot.world`、`snapshot.directives`、`snapshot.sleep`、`snapshot.health`）；`GET /events?limit=20`（`?view=brief` 只吐说话任务书、`?view=proactive` 只筛主动事件）；SSE `GET /stream`；`POST /reset`。
- **插入指令**：`POST /directive`（结构体见下方「紧急悬挂 / 事件插入」），`GET /directives` 看悬挂中/最近的指令。
- **语义判定**：`POST /user {"text":"...","semantics":{...}}` 随消息带，或 `POST /semantics {...}` 后补（结构体见下方「语义判定」），`GET /semantics` 拿说明书；不传 = 中性，行为与以前完全一样。
- **记忆查询**：`POST /recall {"query":{"ask":"status_at","day":"today","clock":"06:00"}}` → 事实卡（结构体、枚举见下方「记忆与连贯性」），`GET /recall` 说明书，`GET /journal?date=YYYY-MM-DD` 看原始日志；日志自动写到 `out/journal/`。

---

## 事件（`type` = proactive / reaction / activity / directive / overlay / weather / emotion / selfcare / profile / disturbance / illness）

### `proactive` —— 主动说话的动机（没有台词）

```json
{
  "type": "proactive", "clock": "17:40",
  "reason": "deferred_reply",
  "motive": "之前 15:00 用户来过消息，当时正在下午上课，没法回；现在结束了，想回他",
  "urgency": 0.85,
  "detail": "把话发出去了，开始期待对方的回复",
  "meta": { "sinceUserMin": 160, "sinceOutMin": 9999, "unansweredBefore": 0, "proactiveToday": 1, "minGapMin": 100, "dailyCap": 4 },
  "state": {
    "clock": "17:40", "sleeping": false, "canReply": true, "replyBlock": null,
    "world": { "dayType": "weekday", "place": { "id": "canteen", "name": "食堂" },
               "activity": { "id": "dinner", "name": "食堂吃晚饭", "canReply": true, "canProactive": true, "since": "17:40", "until": "18:40" } },
    "mood": "有点低落",
    "emotion": { "valence": 0.4, "arousal": 0.22, "loneliness": 0.24, "security": 0.62, "dejection": 0, "anticipation": 0.06, "irritation": 0, "boredom": 0.18 },
    "needs": { "hunger": 0.35, "thirst": 0.4, "sleepiness": 0.3, "stress": 0.2, "energy": 0.68, "socialNeed": 0.45 },
    "growth": { "knowledge": 0.31 },
    "hormones": { "dopamine": 0.5, "oxytocin": 0.45, "...": "共 12 项" },
    "timers": { "minutesSinceUser": 160, "minutesSinceOutbound": null, "unanswered": 0, "awaitingReply": true,
                "awaitingForMin": 12, "awaitingWindowMin": 45,
                "chat": { "active": false, "count": 0, "windowMin": 12 }, "proactiveToday": 1 }
  }
}
```

`reason` 共 7 种：`bored`（无聊，想随便说两句）、`longing`（想他了）、`share_state`（想分享：`shareSource: "body"` 是此刻的生理/情绪/天气状态，`shareSource: "content"` 是小事件攒出来的分享欲——`shareKey` 为 `novel` / `anime` / `tv` / `music`）、`unanswered_followup`（上次没回的试探）、`deferred_reply`（之前不能回的消息现在补回）、`night_wake`（半夜惊醒后纠结半天还是没忍住发的消息——只在 `nightReach>0` 的人设出现，带 `meta.night`，见下方「睡眠扰动」）。（旧名 `morning_reply` 已并入 `deferred_reply`；原第 7 种 `forced` 每日保底已移除。）

#### 说话任务书 `brief`（`mind.say.v1`）—— 给大模型只看这一块

`state` / `meta` / `motive` 是给程序、日志、调试看的机器状态（几十个小数、激素、窗口）；**给大模型/提示词的只有 `brief`**。引擎在发 `proactive` 时已经替它把人话提炼好了：全是定性中文（「有点饿」「刚感冒第 2 天，有点低烧」「刚看完一段小说」），**不带任何身体数值**，免得模型把指标抄进台词、或者像在跟用户汇报身体数据。

```json
"brief": {
  "schema": "mind.say.v1",
  "eventId": "evt-0009",
  "at": { "clock": "06:41", "period": "清晨", "date": "2026-12-14", "weekday": "周一", "dayType": "工作日", "season": "冬", "weather": "阴，有点冷" },
  "who": { "name": "豆包", "gender": "女", "temperament": "外向", "style": "外向：主动、话多、情绪藏不住，想到什么说什么" },
  "where": { "place": "家", "doing": "在家吃早饭", "also": "看动漫" },
  "trigger": { "reason": "longing", "label": "想他了", "why": "已经有一阵子没和对方说上话了，心里空落落的，想找他聊两句", "urge": "normal" },
  "self": { "mood": "有点低落", "body": "不饿、有点口渴、不困、精力不错、还算放松", "feelings": "有点低落、挺孤单的", "health": "健康" },
  "situation": "清晨，豆包在家吃早饭，顺便看动漫；人有点低落、挺孤单的；已经有一阵子没和对方说上话了，心里空落落的，想找他聊两句。",
  "topic": null,
  "replyContext": null,
  "night": null,
  "style": {
    "voice": "像随手发的一条消息，口语、自然、有活人味",
    "length": "短，一两句就够",
    "avoid": ["报数值或身体指标（如「孤独值 0.6」）", "提到系统、引擎、规则这类词", "像在汇报身体状况"]
  }
}
```

| 字段 | 内容 |
|---|---|
| `schema` / `eventId` | 固定 `"mind.say.v1"`；对应 `proactive` 事件的 `id` |
| `at` | 什么时候：`clock` / `period`（凌晨/清晨/上午/中午/下午/傍晚/晚上/深夜）/ `date` / `weekday` / `dayType`（工作日/周末）/ `season` / `weather`（定性，如「阴，有点冷」） |
| `who` | 谁在说：`name` / `gender` / `temperament`（人设名：外向/高冷/…）/ `style`（一句话说话风格） |
| `where` | 在哪、在干嘛：`place` / `doing`（主活动名）/ `also`（正在叠的副事件，没有为 `null`） |
| `trigger` | 为什么此刻想说：`reason`（机器码，同上）/ `label`（「想他了」「无聊了」「补回之前没回的消息」「半夜没忍住」…）/ `why`（一句人话）/ `urge`（`low` / `normal` / `high`） |
| `self` | 此刻自身状态（全定性）：`mood`（引擎心情标签）/ `body`（饿不饿、渴不渴、困不困、精力、压力，顺带想不想人陪）/ `feelings`（情绪词，如「有点低落、挺孤单的」）/ `health`（`健康` 或 `感冒（第 2 天，最难受的时候）：有点低烧、流鼻涕、打喷嚏、咳嗽`） |
| `situation` | 一句话把 `at + who + where + self.feelings + health + trigger.why` 串起来，用于直接塞提示词 |
| `topic` | 仅 `share_state` 非空：`{ key, kind: body|content|weather, label, points[] }`——要分享的话题和要点（如 `sick`：感冒第 2 天+症状；`novel`：刚看小说碰到有意思的内容） |
| `replyContext` | 仅 `deferred_reply` 非空：`{ userText, sentAt, whileDoing, note }`——被卡住的那条用户消息 |
| `night` | 仅 `night_wake` 非空：`{ cause, scene, hesitated, note }`——半夜醒来的原因、噩梦片段、提醒「深夜，对方大概率在睡，别吵人」 |
| `style` | 说话边界（标准里固定）：`voice`（口语、自然）/`length`（短，一两句）/`avoid`（不报数值/指标、不提系统规则、不像汇报身体） |

拿法：`proactive` 事件里自带 `brief`；只想要任务书用 `GET /events?view=brief&limit=20` → `{ok, view:"brief", schema:"mind.say.v1", briefs:[...]}`；只筛主动事件用 `GET /events?view=proactive`。**调用方喂大模型 = `brief`（+ 自己的人格/关系提示词），不要喂 `state` / `meta` / `motive`。**

### `reaction` —— 用户来消息，先看 `canReply`

```json
// 醒着 / 空闲活动：能回
{"type":"reaction","kind":"user_message","canReply":true,"replyBlock":null,"userText":"在吗",
 "detail":"用户来搭话了：孤独骤降，催产素+0.22，多巴胺+0.15，安全感+0.10","state":{...}}

// 正在不能回的活动里：不能回（消息已被记下）
{"type":"reaction","kind":"blocked","canReply":false,
 "replyBlock":{"code":"class_pm","detail":"正在下午上课（学校），15:00–16:40：上课中：不能回消息、不会主动发；先记下，结束后补回"},
 "userText":"在干嘛","detail":"正在下午上课（学校），15:00–16:40：…","state":{...}}
```

### `activity` —— 小世界事件（进入某个活动：锚点 or 自主决定）

```json
{"type":"activity","kind":"start","by":"planner","why":"到饭点了，饿了（饥饿 71%），去食堂",
 "activityId":"lunch","activity":"食堂吃午饭","place":{"id":"canteen","name":"食堂"},
 "canReply":true,"canProactive":true,
 "gain":"饱腹 +0.8、血糖 +0.16、多巴胺 +0.10、压力 −0.08、水分 +",
 "overlay":{"id":"phone","name":"刷手机","icon":"📱","from":"11:50","until":"12:08","minutes":18,"active":true,"gain":"多巴胺 +0.20/小时、压力 −0.04/小时"},
 "from":"11:50","until":"12:29",
 "detail":"到了食堂｜自己决定：到饭点了，饿了（饥饿 71%），去食堂｜同时📱刷手机","state":{...}}
```
`by` 三种：`"anchor"`（硬锚点：睡觉 / 工作日通勤 / 上课，时段固定）、`"planner"`（自己决定的，`why` 给原因，`from/until` 是随机到的时长，已被截断到下一个锚点之前）、`"directive"`（外部指令插入，带 `directiveId`）。`gain` 是这件正事的收益说明，`overlay` 是同时叠加的副事件（没有就是 `null`，见下方「事件叠加」）。

### `overlay` —— 副事件（叠加在主事件旁边的那件事）

```json
{"type":"overlay","kind":"start",
 "overlay":{"id":"novel","name":"看小说","icon":"📖","from":"07:50","until":"08:21","minutes":31,"active":true,"gain":"知识 +0.02/小时、压力 −0.05/小时、多巴胺 +0.04/小时"},
 "main":{"activityId":"class_am","activity":"上午上课"},
 "detail":"📖 一边「上午上课」一边「看小说」（07:50–08:21，31 分钟）｜收益叠加：知识 +0.02/小时、压力 −0.05/小时、多巴胺 +0.04/小时"}
```

### `weather` —— 日历 / 天气事件（每天 00:00 换日或天气变更时发一条）

```json
{"type":"weather","clock":"00:00","dateKey":"2026-12-26",
 "date":{"year":2026,"month":12,"day":26,"weekday":6,"weekdayName":"周六","dateKey":"2026-12-26","dayOfYear":360},
 "season":{"id":"winter","name":"冬"},
 "weather":{"id":"snow","name":"下雪","icon":"🌨️","tempC":{"low":-1,"high":2},"outdoor":"bad","okOutdoor":false,"wet":true,"note":"地上白了一层，路滑"},
 "detail":"2026-12-26 周六 · 冬 · 🌨️下雪 -1~2℃（地上白了一层，路滑）｜🌨️ 下雪了：冷，但有点想拍张照","state":{...}}
```

### `emotion` / `selfcare`

```json
{"type":"emotion","kind":"ignored","detail":"发出的消息 45 分钟没等到回复 → 等待窗口到点还是没回：委屈又沉了一点（+0.18），安全感−0.10，小脾气+0.12，期待落空（累计第 1 次未回）","state":{...}}
{"type":"emotion","kind":"deferred_message_seen","detail":"看到了 15:00 收到的消息（当时正在下午上课，不能回）：用户来搭话了：…","state":{...}}
{"type":"emotion","kind":"wake","detail":"睡醒了，精神恢复了一些","state":{...}}
{"type":"selfcare","kind":"eat","detail":"自己照顾自己：🍜 吃了一碗面（饿 0.799 / 渴 0.406 / 压力 0.237）","state":{...}}
```

### `disturbance` —— 睡眠扰动（`sleep.js`）：做梦 / 噩梦 / 夜醒 / 纠结要不要半夜发消息

睡觉是第一个做了「事件扰动」的活动。夜里不再只是一个 `sleeping` 块，而是有内部节律：

```json
{"type":"disturbance","kind":"nightmare","clock":"03:08",
 "detail":"😱 做噩梦了：「教室空无一人，灯一盏一盏灭掉」—— 猛地惊醒，心咚咚直跳，背后一层冷汗｜被噩梦吓醒：肾上腺素 +0.26、皮质醇 +0.06、安全感 −0.06，心咚咚直跳",
 "state":{...}}
```

`kind` 共 9 种：`dream`（REM 期做梦，一夜最多 3 次）、`nightmare`（噩梦惊醒）、`wake`（自发微醒）、`restless`（醒着时的小动作：翻身/拉被子/开灯/喝水/上厕所/盯天花板/看手机）、`deliberation`（半夜纠结要不要发消息）、`held_back`（纠结完忍住了没发）、`insomnia`（醒来 40 分钟还没睡着，失眠）、`back_to_sleep`（重新睡着）、`sleep_report`（早晨小结：睡着多久/夜醒多久/噩梦几次/质量/欠睡）。

**机制**（全部确定性随机：`calendar.mulberry32(hash(夜key + '|sleep|' + tag))`，同一晚可复现）：

- **睡眠周期**：每 90 分钟一个周期，入睡后 0–20 分钟 `falling`，周期内 0–45 深睡 / 45–70 浅睡 / 70–90 REM；REM 每周期 60% 发一次 `dream`。
- **噩梦**：入睡时按 `pNightmare = clamp(0.06 + 压力×0.20 + 委屈×0.20 + max(0,皮质醇−0.25)×0.18 + 雷雨 0.10, 0.03, 0.55)` 掷一次，落在第 2 或第 3 个周期的 REM 后段惊醒（`severity = clamp(0.45 + 0.30×压力 + 0.35×委屈 + 雷雨 0.10 + rnd×0.12, 0.35, 0.95)`）；`emotion.appraiseNightmare` 加肾上腺素 +0.45k、皮质醇 +0.10k、汗 +0.20k、压力 +0.08k、威胁感 +0.25k、唤醒 +0.22k、安全感 −0.10k、开心 −0.12k（重时流泪），**必醒**。
- **自发微醒**：一夜 20% 概率一次（睡着 2.5–4.5h 后），醒 4–12 分钟自己又犯困。
- **醒来 = `night_awake` 活动**（不是 `sleeping`）：`body.sleeping=false`、`canReply=true`、`canProactive=true`、不能自理（`overlays.js` 对所有副事件 deny）；`mood` 显示「半夜醒着·睡不着 / 半夜醒着·很困」。**睡不着算醒着**，所以这期间用户发消息能回。
- **犯困点**：噩梦后约 22–36 分钟才重新犯困（`sleepyAtMin`），此前不困；到点后每分钟重新入睡概率 `0.032×(1+min(1.6, 超时/15))×系数`（噩梦严重度、失眠 ×1.25、刚和用户聊过 ×1.7、在玩手机 ×0.35、肾上腺素/皮质醇、平静度）；看手机还会把犯困点往后推。醒来超过 40 分钟没睡着标 `insomnia`（小脾气 +0.08、压力 +0.05）。
- **心理斗争（只有 `nightReach>0` 的人设才会）**：外向/黏人深夜惊醒后，`awakeMin≥4` 时判一次要不要纠结（噩梦严重度 / 孤独≥0.50 / 委屈≥0.45 或开心≤0.30 / 催产素≥0.72 或开心≥0.80 都能推一把）；通过后 8–22 分钟里掷「发还是不发」：怕吵醒用户（02:00–04:30 最克制 `timeFear=0.62`）、之前有消息没回 ×0.35、越外向越忍不住。发了 → `proactive · reason="night_wake"`（`meta.night = {cause, severity, drive, deliberationMin, awakeMin, clock, scene}`，占当天 `dailyCap`）；没发 → `held_back`。**高冷/内向 `nightReach=0`，不纠结、不半夜发消息**。纠结/醒着期间用户来消息了（或看见之前被卡的消息）→ 纠结取消（`nightMsg` 记 `held`）、安全感 +0.6k、犯困点缩到 ≤8 分钟（`wake.replied=true`）。
- **早晨 `sleep_report`**：睡醒时算 `sleepDebt`（欠睡 0..1）写进生理层——白天困意涨得更快（`sleepPressure ×(1+0.55×debt)`）、能量目标更低（−0.16×debt）、疲劳/压力目标更高（+0.14×debt / +0.06×debt）；质量 <0.75 额外加压力/皮质醇。`snapshot.sleep` 实时可见：`{inNight, nightKey, mode, phase, asleepMin, awakeMin, awakenings, dreams, nightmares, nightMsg, sleepy, wake:{at,cause,severity,awakeMin,sleepyInMin,insomnia,deliberating,replied}, lastNight, debt}`。
- **人设旋钮**：`nightReach = clamp01((E−0.35)/0.55)`（高冷 0 / 内向 0 / 中性 ≈0.27 / 外向 ≈0.82 / 黏人 ≈0.85）。

**实测频率**（30 天快进，冬 2026-12-14 起）：

| 档案（人设） | 噩梦 | 夜醒晚数 | 纠结 → 发出 / 忍住 | 失眠 | 平均夜睡 | 平均质量 | 平均欠睡 | `lifecheck` |
|---|---|---|---|---|---|---|---|---|
| 豆包（外向） | 10 | 14 / 30 | 9 → `night_wake` 2（03:26、01:55，均为噩梦惊醒后）/ 6 | 5 | 7.5h | 0.90 | 21 分 | 29 完整天 0 硬伤 |
| DeepSeek（高冷） | 10 | 14 / 30 | 0 → 0 / 0 | — | 7.5h | 0.91 | 20 分 | 30 天 0 硬伤 |

### `illness` —— 疾病层 v1：感冒（`illness.js`）

> 事件里的 `id` 仍是引擎统一编号 `evt-NNNN`；这次感冒的编号放在 `coldId`（如 `"cold-1"`），别拿 `id` 当感冒编号。

```json
{"type":"illness","kind":"onset","clock":"06:40","coldId":"cold-1","illness":"cold",
 "day":1,"severity":0.25,"expectedDays":3.3,"feverExpected":true,
 "detail":"🤧 早上起来嗓子发干、鼻子有点堵，头也沉沉的——感冒了（大概是这两天在外面吹了风、受了凉）｜感冒了：有点烦、有点脆弱（效价 −0.10、小脾气 +0.08、安全感 −0.05）",
 "state":{...}}
```

`kind` 共 8 种：`onset`（发病，只在白天醒着时发）、`worse`（进入最难受阶段，一次）、`turning`（peak→好转，一次）、`fever_up`（体温 ≥37.8℃）、`fever_down`（体温 <37.2℃；退烧后 6 小时内不再重复报「又烧起来了」）、`medicine`（`med: "cold"` 感冒药 / `"antipyretic"` 退烧药）、`fit`（`symptom: "sneeze" | "cough" | "nose"` 小症状，白天醒着才会、每天最多 6 次）、`recovered`（康复；白天醒着才结算，不会半夜突然病好）。

**机制**（确定性随机，同一日期可复现）：

- **起因 · 受寒暴露**：`state.illness.exposure`（0..1.5）只在清醒、不在夜里、且在户外（`placeId==='road'` 或户外活动；温泉除外）时累积，每小时按天气：雷阵雨 0.30 / 小雨 0.22 / 下雪 0.14 / 雾 0.05 / 阴 0.03 / 多云·晴 0.02；非湿冷天若平均气温 ≤8℃ 再加 `0.035+(8−mid)×0.006`；锻炼出汗吹风 ×1.35；之后按 τ=30h 自然散掉。
- **免疫** `immunity`（0.15..0.95，基线 0.72）：每 tick 往基线回 `(0.72−imm)×天×0.6`；欠睡 >0.2、压力 >0.45、受寒 >0.2、正在生病分别扣一点（欠睡扣最多）。
- **每晚判定**：睡着时每个 `dateKey` 只判一次；病好后 12 天内不再判（病后免疫）。`p = clamp(0.012 + exposure×(0.62−0.28×imm) + max(0,0.55−imm)×0.14 + 冬天 0.005, 0.003, 0.55)`，种子 `dateKey|illness|cold`。掷中写 `pending`，**第二天早上醒着才发作**（不会睡着睡着突然打喷嚏）。
- **病程**：3–5 天；`peakSeverity`、`feverMax`、`durationMin` 由免疫/欠睡/随机种子决定。进度速度：睡着 ×1.28、在 `rest_sick` ×1.12、被关心（最多 3 次，每次 +5%）、感冒药中 +6%、免疫 >0.5 稍快；还在受寒（>0.25）会拖慢（最低 ×0.70）。阶段按进度占比：<0.08 `onset`（刚发作）→ <0.50 `peak`（最难受的时候）→ <1 `recovering`（在好转）→ 康复。
- **症状（0..1）**：流鼻涕 / 打喷嚏 / 咳嗽 / 嗓子疼 / 头疼 / 没力气 / 没胃口（随 `severity` 和阶段变化；感冒药把症状压到约 55% 持续 5 小时）。**发烧**：有 `hasFever` 时按病程曲线升起、夜里再高 0.06；退烧药 4 小时内把目标压到 35%；`tempC = 36.5 + 2.2×feverLevel`。
- **写进生理层**：`body.inner.sick` / `body.inner.fever`（τ=12 分钟跟上）→ `physio-core` 据此调：白天困意涨得更快 `×(1+0.55·debt+0.30·sick)`、睡时能量目标更低、白天能量目标 −0.14·sick、疲劳目标 +0.16·sick、胃排空 ×(1−0.18·sick)、饥饿素目标 ×(1−0.22·sick)、水合流失 ×(1+0.7·fever)、压力目标 +0.07·sick+0.05·fever、皮质醇目标 +0.05·sick、心率 +15·fever；`mood` 在发烧 ≥0.45 显示「发烧难受」、sick ≥0.52 显示「感冒难受」。
- **吃药**：病中、在家、醒着、非夜里，`severity≥0.25` 自己吃感冒药（首剂 20–50 分钟后，之后每 8–11 小时一次，最多 14 次；`reliefUntil=now+300`、水合 +0.15、压力 −0.03）；`tempC≥37.9 或 feverLevel≥0.5` 吃退烧药（每 8–10 小时，最多 10 次；`feverReliefUntil=now+240`、水合 +0.20）。
- **情绪**：`emotion.appraiseColdOnset`（效价 −(0.08+0.06k)、小脾气 +0.08、安全感 −0.05、压力 +0.05、皮质醇 +0.04）；病中 `tickEmotion` 带 `sick`：委屈/小脾气目标抬高、安全感目标略低、唤起伏 +0.05·sick、效价目标 −0.12·sick；康复 `appraiseColdRecovered`（效价 +0.12、安全感 +0.06、小脾气 −0.08）。
- **被关心**（`illness.comfort`）：用户消息的语义判定是 `care`（关心/心疼）或 `affection`（示好/喜欢）且正在病中 → 三个入口都生效（`/user`、`/semantics` 后补、被卡住消息的 `deferred_message_seen`）：`comfortCount+1`、`careBonus+1`（最多算 3 次）、压力 −0.08、皮质醇 −0.06、催产素 +0.10、安全感 +0.08、小脾气 −0.08、效价 +0.05，反应文字末尾多一句；`reaction`（/返回体）带 `comfort` 字段（没有生病时为 `null`/不出现）。
- **世界 / 日程**：新主活动 `rest_sick`「在家养病」（`place=home`、`canReply=true`、`canProactive=true`、每小时压力 −0.03，恢复加快）；`planner` 在 `sick≥0.30` 时**排除** `exercise / hotspring / gaming / internet / club / hangout / grocery / call / walk`，新增候选 `rest_sick`（分数 `0.28+sick×1.05+精力低加分−今天做过×0.12`），自习/写作业减分、歇着加分；`overlays.js` 允许 `rest_sick` 叠 看小说/看动漫/看电视/听歌/刷手机。病中仍然可以回消息（`canReply` 只由主活动决定，感冒本身不封口）。
- **主动消息**：`shareEligible` 在「哭」之后加一条：`severity≥0.42 → 'sick'`；`decideProactive` 里单独冷却：距上次 `sick` 分享（`state.lastSickShareAt`）≥420 分钟，概率 `shareChancePerMin×0.6×被冷落折扣`（比普通状态分享低、慢，免得一整天念叨「我病了」）；`motive.js` 的 `share_state` 文案带症状摘要 + 病程第几天 + 阶段（「感冒了（流鼻涕、打喷嚏、发烧 38.1℃，病程第 1 天，最难受的时候），人昏昏沉沉的，想跟他说说难受」），`urgency = 0.42+0.40×severity`。半夜 `night_awake` 仍走 `night_wake`，不会因为生病就半夜发消息。
- **对调用者可见**：`GET /status` 顶层 `health` 与 `snapshot.health`（`/status` 里每条 `state` 也带）；没生病时 `{sick:false, immunity, exposure, incubating, lastRecovered, history:[最近5次]}`，病中追加 `{id, name:'感冒', phase, phaseName, day, severity, expectedDays, symptoms{7项}, fever{on,tempC,level,hasFever}, meds{cold,antipyretic,lastAt}, comforted, since, startDateKey}`。`lifecheck.js` 把 `illness` 事件写进当天备注（「感冒开始/发烧/感冒好了」，不算硬伤）。
- **没有的手工开关**：没有「现在就让他感冒」的 HTTP 接口；靠每晚判定 + 日期种子复现——冬 2026-12-23 00:00 起步，12-24 06:40 自然发病（2027-01-11 起步则是 01-12 06:40）。

**实测（修复后复测）**：

| 场景 | 结果 |
|---|---|
| 冬 30 天快进（2026-12-14 起，豆包外向，`--scale=2400 --tickms=10`） | 2 次感冒：12-24 06:40 `onset`（带烧，12-27 06:40 白天 `recovered`，实际 3 天，药 9 次，`fit` 每天 6 次共 18）→ 01-12 06:40 第二次（间隔 19 天 ≥12）；`rest_sick` 被选 21 次；`proactive` 9 条（`longing` 6、`unanswered_followup` 1、`night_wake` 2——12-26 03:26 病中做噩梦）、无深夜新毛病；`lifecheck` 29 完整天 **0 硬伤**；发烧每轮间隔 ≥6 小时（4 起 4 落，不再分钟级反复）；`recovered` 在 06:40 醒着时发、`since` 正常 |
| HTTP 端到端（12-23 00:00 起 ×2400，豆包外向，`ill-http-test`） | 12-24 06:40 `onset`（`expectedDays 3.3`、`feverExpected true`、效价 −0.10/小脾气 +0.08）→ 11:04 上课中 `canReply=false`、`mood="发烧难受"`、`health.sick=true`、`fever.tempC=37.8`、7 项症状有值 → 11:51 发「关心/心疼」`{cause:'care'}`：`canReply=true`、返回 `comfort`、`health.comforted 0→1`、安全感 0.38→0.74、催产素 0.50→0.98、小脾气 0.34→0.02、压力 0.36→0.07、反应文字末句「生病时被关心了一下…恢复会快一点点」→ 12-27 06:40 `recovered`（`days 3`、`meds 8`、`comfortCount 1`）→ `/status` `health.sick=false`，`lastRecovered` 入档 |
| 回归（加疾病层后重跑） | 语义 `sem-test2`：7 种拒绝全 400、挂起/补看/睡着路径与之前一致；夸/骂 `abuse-test`：夸 20 → v=1 开心、骂 20 → 委屈、又夸又骂 → 低落、骂后夸回仍能恢复；睡眠 `sleep-http-test2`：A 噩梦惊醒→`night_awake`→`deferred_reply`→关心→续睡→再被卡、B 纠结 14 分→`night_wake` 03:26、C 高冷 0 纠结 0 半夜消息——全部通过、输出与加病前一致 |

---

## 日历 · 星期 · 季节 · 天气（`calendar.js`）

### 日期与星期
- 起始日期 `cal0`：默认现实今天（`--date=YYYY-MM-DD` 可指定）；第 N 天 = `cal0 + N`（UTC 算日期，不受时区影响）。
- 每天自动推进「年 / 月 / 日 / 星期 / 年内第几天」；**星期直接决定 `dayType`**（周六/周日 → `weekend`，其余 → `weekday`），不再单独存 `weekday0`。
- 所有事件和 `state.date` 都带：`{ year, month, day, weekday, weekdayName, dateKey, dayOfYear, season }`。

### 季节（按月份）与作息界限
| 季节 | 月份 | 起床 | 入睡 | 气温区间 | 天气分布（相对权重） |
|---|---|---|---|---|---|
| 春 `spring` | 3–5 | 06:30 | 23:00 | 13–23℃ | 晴 3 / 多云 3 / 阴 2 / 小雨 2.5 / 雷阵雨 0.4 / 雪 0.02 / 雾 0.5 |
| 夏 `summer` | 6–8 | **06:00** | **23:20** | 27–35℃ | 晴 4 / 多云 2 / 阴 1 / 小雨 2.8 / 雷阵雨 1.2 / 雾 0.1 |
| 秋 `autumn` | 9–11 | 06:30 | **23:10** | 14–24℃ | 晴 4 / 多云 3 / 阴 2 / 小雨 1.4 / 雷阵雨 0.2 / 雾 0.8 |
| 冬 `winter` | 12–2 | **06:40** | **22:50** | 1–10℃ | 晴 2.5 / 多云 2 / 阴 3 / 小雨 0.5 / 雪 2.5 / 雾 0.8 |

季节只挪「起床 / 入睡」两个锚点（`wakeShift / sleepShift`），白天的课表、饭点不动；醒来时间同步给生理层（`body.wakeHour`）。夜睡：春 7.5h / 夏 6.7h / 秋 7.3h / 冬 7.8h（都 ≥6.5h，见下方「时间流逝与生活规律检查」）。

### 天气（按日期确定性生成，当天不变）
| id | 名字 | 适合户外 | 含义 / 影响 |
|---|---|---|---|
| `sunny` | 晴 ☀️ | ok | 血清素 +0.06、多巴胺 +0.04；可分享 |
| `cloudy` | 多云 ⛅ | ok | 血清素 +0.02 |
| `overcast` | 阴 ☁️ | so-so | 血清素 −0.03、压力 +0.02 |
| `rain` | 小雨 🌧️ | bad | 血清素 −0.04、压力 +0.03；可分享 |
| `storm` | 雷阵雨 ⛈️ | bad | 血清素 −0.05、压力 +0.06、皮质醇 +0.05；可分享 |
| `snow` | 下雪 🌨️ | bad | 内啡肽 +0.03、多巴胺 +0.03、压力 +0.02；可分享 |
| `fog` | 雾 🌫️ | so-so | 血清素 −0.02 |

天气通过「用 `dateKey` 做种子的伪随机」抽出来：**同一天永远同一种天气**，重启/读档不会变（`--weather=` 可强制调试）。每种天气带 `tempC: {low, high}`（季节气温区间 + 天气偏移）。

天气对世界的实际作用：
1. **户外活动被替换**：`outdoor: true` 的活动在 `outdoor === 'bad'` 的天气里自动换室内替代（`badWeatherAlt`）——`exercise`→`study`（下雪/下雨改去图书馆自习）、`walk`→`relax`（回家呆着）、`hotspring`→`relax`（但**下雪泡温泉保留**）。`activity` 事件的 `detail` 会写明「🌨️下雪，室外的「操场锻炼」改成了「图书馆自习」」。
2. **天气影响活动**：planner 的 `ok()` 对户外活动直接判天气不行（雨/雪/雷阵雨时 `exercise/walk` 排除；`hotspring` 只有雨/雷排除、下雪保留），`chooseNext` 还有一道 `badWeatherFor → weatherAlt` 双保险；季节影响 `hotspring/gaming/exercise/walk` 分值。
3. **心情/激素**：换日时 `world.applyWeather` 给一次冲击（见上表）。
4. **可分享**：晴/雨/雪/雷阵雨进入 `share_state` 的候选（`shareKey: "weather"`，受原有冷却 150 分钟和概率 0.03/分钟约束），动机写成「外面🌨️下雪 -1~2℃…」。
5. **对外可见**：`weather` 事件 + `state.date` / `state.weather` + `/status` 的 `counters.world.dateKey/season/weather`。

---

## 小世界：事物集合 + 事件集合 + 执行

全部在 `world.js`（地点/活动/效果）与 `planner.js`（决定下一件事），纯数据 + 纯函数，改完重启生效。daemon 每个 tick 调 `tickWorld()`：**先看硬锚点（睡觉/上课），否则看 planner 定的当前自由块是否还没过期；过期了就让 planner 现场决定下一个活动**（进入新地点 → 施加进入效果 → 发 `activity` 事件 → 处理积压的待回消息）。

### 地点 / 事物集合（`PLACES`）

| id | 名字 | 类型 | 物品 / 设施（things） |
|---|---|---|---|
| `home` | 家 | home | 床、书桌、台灯、冰箱、锅、洗衣机 |
| `school` | 学校 | school | 课桌、黑板、讲台、粉笔、书包 |
| `canteen` | 食堂 | food | 打饭窗口、餐盘、汤桶、长桌、筷子 |
| `playground` | 操场 | sport | 跑道、篮球架、单杠、看台 |
| `library` | 图书馆 | study | 书架、阅览桌、台灯、借书机 |
| `netcafe` | 网吧 | fun | 电脑、耳机、沙发、泡面、快乐水 |
| `hotspring` | 温泉 | rest | 温泉池、毛巾、躺椅、淋浴 |
| `road` | 路上 | transit | 行道树、小卖部、共享单车、红绿灯 |
| `supermarket` | 超市 | shop | 货架、购物车、收银台、冰柜、生鲜区 |
| `club` | 社团活动室 | social | 长桌、白板、投影仪、音箱、沙发 |
| `cafe` | 咖啡馆 | fun | 吧台、卡座、咖啡机、蛋糕柜、落地窗 |

（共 11 个地点。）每个地点带 `x, y`（0–100 的示意坐标，给以后 2D 地图用）。

### 活动 / 事件集合（`ACTIVITIES`）—— 看 canReply / canProactive

| id | 活动 | 地点 | 能不能回消息 `canReply` | 能不能主动发 `canProactive` | 对身体做什么 |
|---|---|---|---|---|---|
| `sleeping` | 在家睡觉 | home | ❌ | ❌ | 睡着（生理恢复） |
| `night_awake` | 半夜醒着（睡不着/很困） | home | ✅ | ✅ | 醒着不算睡；只能小动作（翻身/喝水/看手机…），不叠副事件 |
| `breakfast` | 在家吃早饭 | home | ✅ | ✅ | 吃：胃填满、血糖↑ |
| `commute_am` / `commute_pm` / `commute_night` | 上学 / 回家路上 | road | ✅ | ✅ | — |
| `class_am` / `class_pm` | 上午 / 下午上课 | school | ❌ | ❌ | 每小时压力 +0.03、多巴胺 −0.02 |
| `lunch` / `dinner` | 食堂吃午饭 / 晚饭 | canteen | ✅ | ✅ | 吃 + 喝水 |
| `nap` | 回家午休 | home | ❌ | ❌ | 精力 +0.15、睡眠压力 −0.15、压力 −0.08 |
| `exercise` | 操场锻炼 | playground | ❌ | ❌ | 内啡肽 +0.18、肾上腺素 +0.15、多巴胺 +0.10、出汗、压力 −0.12；每小时内啡肽 +0.04 |
| `study` | 图书馆自习 | library | ❌ | ❌ | 压力 +0.04；每小时压力 +0.015、血清素 +0.02 |
| `gaming` | 网吧打游戏 | netcafe | ❌ | ❌ | 多巴胺 +0.10；每小时多巴胺 +0.30、内啡肽 +0.10、压力 −0.12 |
| `internet` | 网吧上网 | netcafe | ✅ | ✅ | 每小时多巴胺 +0.12、压力 −0.06 |
| `homework` | 在家写作业 | home | ❌ | ❌ | 每小时压力 +0.02 |
| `relax` | 在家自由时间 | home | ✅ | ✅ | 每小时多巴胺 +0.03、压力 −0.03 |
| `walk` | 操场散步 | playground | ✅ | ✅ | 内啡肽 +0.06；每小时内啡肽 +0.03、压力 −0.04 |
| `hotspring` | 泡温泉 | hotspring | ✅ | ✅ | 内啡肽 +0.35、皮质醇 −0.30、压力 −0.35（周末压力大时才去） |
| `cook` | 在家做饭 | home | ✅ | ✅ | 吃（比食堂多一点）：饱腹 +0.88、多巴胺 +0.14、催产素 +0.04、压力 −0.10；选到它会在当天记成 `lunch`（15:00 前）或 `dinner`，一天不会既做饭又再吃食堂 |
| `laundry` | 在家洗衣服 | home | ✅ | ✅ | 压力 −0.04、血清素 +0.02、多巴胺 +0.02；每小时压力 −0.02（周末上午优先，一天一次） |
| `grocery` | 超市买东西 | supermarket | ✅ | ✅ | 多巴胺 +0.08、压力 −0.05；每小时压力 −0.02（一天一次） |
| `club` | 社团活动 | club | ❌ | ❌ | 社交 +0.35、催产素 +0.18、多巴胺 +0.10、压力 −0.10；每小时催产素 +0.06、多巴胺 +0.03（隔天一次，晚间/周末下午） |
| `call` | 给朋友打电话 | home | ❌ | ❌ | 社交 +0.30、催产素 +0.15、压力 −0.10、多巴胺 +0.04；每小时催产素 +0.05、压力 −0.03（不连天） |
| `hangout` | 和朋友去咖啡馆 | cafe | ✅ | ✅ | 社交 +0.40、催产素 +0.20、多巴胺 +0.14、压力 −0.12；每小时多巴胺 +0.05、压力 −0.04、催产素 +0.04（周末下午，一天一次） |

（共 24 个活动：主活动 18 → 24。）**社交类活动补上了生理层的「社交需求」**：`N.social` 原来只降不涨（醒着约 15 小时跌到 0），现在衰减放慢到醒着约 48 小时跌到 0（`physio-core.js` 的 `dtMin/2880`），社团/打电话/咖啡馆/和 `play` 都能把它加回来，`needs.socialNeed = 1 − social` 可见。

`canReply=false` 的活动就是「**执行过程中收到消息不可回复**」的特殊状态，`replyBlock.code` 直接用活动 id；`canProactive=false` 的活动里**不会产生 `proactive` 事件**（上课不聊天、开黑不冒泡、睡觉不发消息）。

### 日程 = 硬锚点 + 自主规划器（`planner.js`）

固定时间表已取消。现在一天里只有两类时间：

**① 硬锚点（不可动）**
| 锚点 | 工作日 | 周末 |
|---|---|---|
| 睡觉 | 春 23:00–06:30 / 夏 23:20–06:00 / 秋 23:10–06:30 / 冬 22:50–06:40 | 同左 |
| 上学 | 07:10–07:50 通勤、07:50–11:50 上午课、13:40–14:00 通勤、14:00–16:40 下午课（均 `canReply=false`，通勤除外） | 无 |

**② 其余全部自由**：每到一个决定点（上一个活动结束 / 锚点结束 / 新的一天），`planner.chooseNext()` 给所有候选活动打分，取最高分，从该活动的 `dur` 区间里随机取一个时长（截断到下一个锚点开始之前），到点再重新决定。所以每天自然不同。

| 候选活动 | 可考虑时段 | 触发条件 | 打分依据（越大越想做） | 时长 |
|---|---|---|---|---|
| `breakfast` | 05:30–10:20 | 饥饿≥34%，当天没吃过 | `0.12 + (饥饿−0.30)×2.4`，8 点前 +0.22 | 25–45 分 |
| `lunch` | 11:00–14:00 | 饥饿≥34%，当天没吃过 | 同上，饭点 +0.28 | 30–50 分 |
| `dinner` | 17:00–20:00 | 饥饿≥34%，当天没吃过 | 同上，饭点 +0.26 | 30–55 分 |
| `nap` | 12:20–14:30 | 精力<0.72 或 困意>0.42，当天没午休 | `0.12 + (0.72−精力)×1.8 + 困意×0.5`，13:30 前 +0.22 | 25–50 分 |
| `homework` | 17:40–23:30（工作日） | 当天还没写 | `0.30 + 越晚越急(0→1.15) + 不焦虑 +0.14` | 50–85 分 |
| `study` | 07:00–22:30 | 压力<0.82 且 精力>0.30 | `0.18 + 工作日晚上/周末上午加分 + 平静加分 − 今天做过×0.32 − 22:00 后 −0.5` | 40–80 分 |
| `gaming` | 09:00–23:00 | 精力>0.30 | `0.02 + (压力−0.25)×1.1 + 周末/晚上/下雨 +0.08 − 做过×0.45 − 太累 −0.3` | 50–110 分 |
| `internet` | 08:00–23:00 | 精力>0.25 | `0.03 + (压力−0.30)×0.7 + 下雨/晚上加分 − 做过×0.5` | 30–65 分 |
| `relax` | 05:40–23:30 | 总是可以 | `0.14 + 压力×0.5 + 精力低加分 + 22:00 后 +0.20 − 做过×0.18` | 25–60 分 |
| `rest_sick` | 06:00–23:20 | 感冒 `sick≥0.25`（病中会排除运动/温泉/网吧/社团/咖啡馆/超市/打电话/散步） | `0.28 + sick×1.05 + 精力低加分 − 今天做过×0.12`（感冒时歇着加分、自习/写作业减分） | 45–110 分 |
| `exercise` | 07:00–18:40 | 天气能户外、精力>0.45、不是太撑 | `0.06 + 压力×0.85 + 16:00 后 +0.12 − 做过×0.7` | 35–65 分 |
| `walk` | 07:00–19:00 | 天气能户外 | `0.06 + 压力×0.5 + 晴天 +0.16 + 周末 +0.08 − 做过×0.5` | 25–55 分 |
| `hotspring` | 08:00–22:20 | 天气不是雨/雷（下雪可以）、压力≥0.42 | `(压力−0.38)×1.7 + 冬天 +0.10/秋天 +0.04/夏天 −0.10 + 周末 +0.06 − 做过×1.2` | 45–80 分 |
| `cook` | 10:30–13:00 / 17:00–19:20 | 饥饿≥34%、当天还没做饭也没吃那顿食堂 | `0.10 + (饥饿−0.30)×2.2 + 周末 +0.20/工作日 +0.02 + 晚饭档 +0.10 + 压力≥0.45 加 0.06` | 30–60 分 |
| `laundry` | 09:00–20:00 | 精力>0.35、一天一次 | `0.08 + 周末 +0.22/工作日 +0.04 + 上午 +0.12` | 20–35 分 |
| `grocery` | 09:00–20:30 | 精力>0.35、不太撑、一天一次 | `0.06 + 周末 +0.16/工作日 +0.03 + 17:00 后 +0.10 + 压力≥0.40 加 0.05` | 20–40 分 |
| `club` | 16:00–21:30（周末 14:00 起） | 社交需求≥0.55、距上次≥2 天 | `(社交−0.50)×1.6 + 周末/工作日 + 晚上 +0.08 + 精力>0.5 +0.05 − 当天做过×1.2` | 50–90 分 |
| `call` | 08:00–22:00 | 社交需求≥0.60、精力>0.30、距上次≥1 天 | `0.05 + (社交−0.55)×1.4 + 19:00 后 +0.12 + 周末 +0.06 − 当天做过×1.2` | 15–35 分 |
| `hangout` | 13:00–21:00（仅周末） | 精力>0.45、社交需求≥0.55、一天一次 | `0.12 + (社交−0.50)×1.2 + 压力≥0.35 加 0.08 + 坏天气 +0.04` | 70–120 分 |
| 兜底 | — | 最高分 <0.12 | 回家 `relax` | 25–40 分 |

跨天冷却：`plan.lastDone`（活动 id → 上次做的 dayIdx），`club` 隔 ≥2 天、`call` 不连天、`hangout` 只在周末；`dayIndex` 和 `lastDone` 由 daemon 传给 planner。

每条候选的最终分数 = 上表分值 + **随机扰动 0~0.16**（种子 = `日期 + 当天第几次决定`，同一天可复现、不同天/不同次不同）。`activity` 事件带 `by: "planner"` 和 `why`（人话原因），`from/until` 是这次自己定的时段；`state.plan` 记录今天做过什么（`counts`、`homeworkDone`、`freeUntil`、`decisions`）。想加一个活动/改偏好，只改 `planner.js` 的 `CANDIDATES` 表。

**生物钟**：春 23:00 / 夏 23:20 / 秋 23:10 / 冬 22:50 进入睡觉锚点 → 躺下（`body.sleeping=true`）→ 次日 06:30 / 06:00 / 06:30 / 06:40 生理睡饱自己醒（`emotion · wake`）→ 醒来后 planner 按状态决定先吃饭还是先干别的。睡觉期间 `canReply=false`、`canProactive=false`，不会发任何主动事件。如果一天被跳过（比如从别的时段启动），日程也按当前时钟直接落到对应的锚点或决定；从睡着的活动切出来时若生理还睡着会强制叫醒。

**天气/季节**：坏天气时 planner 的 `ok()` 会直接排除户外活动（下雨、下雪、雷阵雨的 `exercise/walk`；`hotspring` 只有雨/雷排除，下雪保留）；季节影响 `hotspring/gaming/exercise/walk` 的分值和起床/入睡锚点。

**不能回复 → 活动结束后补回**：在 `canReply=false` 的活动里收到用户消息 → 只返回 `canReply=false, queued=true` 并记进 `pendingBlockedReply` → 等换到下一个 `canReply=true` 的活动时：`deferred_message_seen`（补评情绪：孤独骤降、催产素↑）→ 紧接着一条 `proactive · reason="deferred_reply"`，`motive` 里写明「之前 15:00 用户来过消息，当时正在下午上课，没法回；现在结束了，想回他」。

**自理**：饥饿 ≥0.78 吃面、口渴 ≥0.70 喝水、压力 ≥0.72 泡温泉——只在 `canSelfCare !== false` 的活动里生效（上课/自习/开黑/锻炼/午休/睡觉/写作业时不会加餐）。

---

## 回复闸门：`canReply`（调用方先看这个）

| 字段 | 位置 | 含义 |
|---|---|---|
| `canReply` | `POST /user` 返回值、`GET /status` 顶层、`snapshot`、每条事件的 `state`、`reaction` 事件根 | `true` 可以回复；`false` **当前活动不能回** |
| `replyBlock` | 同上 | `null` 或 `{ code, detail }`；`code` 是活动 id：`sleeping` / `class_am` / `class_pm` / `study` / `gaming` / `exercise` / `nap` / `homework`（半夜醒了是 `night_awake`，`canReply=true`，不算 block） |
| `state.world` | 每条事件 / `/status` | 现在在哪：`dayType`、`place{id,name}`、`activity{id,name,canReply,canProactive,by,since,until}`（`by` = `anchor` / `planner` / `directive`） |

```json
// POST /user（上课中）
{"ok":true,"canReply":false,"replyBlock":{"code":"class_pm","detail":"正在下午上课（学校），15:00–16:40：上课中：不能回消息、不会主动发；先记下，结束后补回"},"queued":true}

// POST /user（晚饭时间 / 家里发呆 / 路上 / 散步 / 上网 / 泡温泉…）
{"ok":true,"canReply":true,"replyBlock":null,"reaction":{"kind":"user_message","detail":"用户来搭话了：孤独骤降，催产素+0.22…"}}
```

调用逻辑：**`if (res.canReply) 自己写回复发出去；否则别回`**。也可以先 `GET /status` 看 `canReply`。

---

## 事件叠加（副事件）+ 收益（`overlays.js`）

**机制**：每进入一个主事件（吃饭 / 上课 / 自习 / 在家歇着 / 走路…），系统按该主事件允许的副事件清单随机挑一个（或不叠）：
- 副事件与主事件**并行**，从主事件开始那一刻就一起开始，**时长 ≤ 主事件时长**（从副事件自己的 `dur` 里随机，再截断到主事件结束前）；
- **收益同时拿**：主事件的 `enter / perHour` 照常生效，副事件的 `perHour` 每个 tick 再额外叠加（相加），比如「吃午饭 + 刷手机」= 饱腹/血糖照常涨外加多巴胺 ↑、压力 ↓；
- 睡觉、午休不叠任何副事件；**上课没有手机**（`phone` 在 `class_am / class_pm` 被禁），但可以看小说、看动漫（纸质/离线）；
- 同一个时段可复现（种子 = `日期 | overlay | 主事件id | 开始分钟`）。
- 主事件若中途被指令打断，新主事件重新挑副事件；同一个主事件块持续期间副事件不变、到期（`until`）后自动不再结算收益但记录留在 `state.world.overlay`。

| 副事件 | 能叠在哪些主事件上 | 时长 | 收益（每小时的额外叠加，随机抽取时按此比例结算） | 分享欲 |
|---|---|---|---|---|
| 📱 `phone` 刷手机 | 除 睡觉 / 午休 / 上午课 / 下午课 / 锻炼 **以外都可以**（吃饭、通勤、自习、写作业、开黑、上网、散步、温泉、歇着…） | 5–25 分 | 多巴胺 +0.20、压力 −0.04 | 不涨（滑完就忘；它又哪儿都能叠，给了会变第二条保底通道） |
| 📖 `novel` 看小说 | 除 睡觉 / 午休 / 锻炼 / 泡温泉 以外都可以（**包括上课、吃饭**） | 10–40 分 | 知识 +0.02、压力 −0.05、多巴胺 +0.04 | +1.4/小时 |
| 🎬 `anime` 看动漫 | 早饭/午饭/晚饭、上午课/下午课（离线）、在家歇着、网吧上网 | 10–35 分 | 多巴胺 +0.16、压力 −0.08 | +1.1/小时 |
| 📺 `tv` 看电视 | 早饭/午饭/晚饭、在家歇着 | 10–40 分 | 多巴胺 +0.14、压力 −0.07 | +0.9/小时 |
| 🎧 `music` 听歌 | 除 睡觉 / 午休 / 上课 / 锻炼 / 社团 / 打电话 **以外都可以**（吃饭、走路、自习、写作业、上网、歇着、超市…） | 10–40 分 | 多巴胺 +0.06、血清素 +0.02、压力 −0.03 | +0.5/小时 |
| （不叠） | 权重 0.45，和上面 1.0 / 0.65 / 0.5 / 0.45 同尺度随机；`music` 0.75 | — | — | — |

**分享欲（`shareDrive`，0..1，只有「有内容的小事件」专属）**：看小说 / 看动漫 / 看电视时按上表的速度往上涨（`state.shareDrive`，副事件在跑才结算），自然消退时间常数 150 分钟（约 2.5 小时退到 1/e，睡前看的不会憋到第二天）。涨过 **0.45** 后，`share_state` 多出一个「内容分享」候选（`shareKey` = `novel` / `anime` / `tv`，`shareSource: "content"`，motive 写成「刚在看小说，看到一段有意思的内容（分享欲 55%），想跟他聊聊」）；**它不另开一条触发线**：和生理/情绪/天气分享共用同一个 `share_state` 通道——同一个概率 `shareChancePerMin`（表达欲旋钮管）、同一个冷却 `shareCooldownMin`、同一个每日上限、同一个被冷落折扣。说出口或被用户先开口聊上后分享欲清空/打 0.35 折，想要得重新看。`snapshot.shareDrive / shareSrc`、`proactive.shareKey / shareSource`、`proactive.meta.shareDrive` 可见。

**为什么吃饭时能回消息**：`canReply` 仍由**主事件**决定（吃饭、在家歇着、上网、散步、通勤、温泉为 `true`；睡觉、上课、午休、自习、开黑、锻炼、写作业为 `false`）——吃饭之所以回得了，是因为吃饭是 `canReply=true` 的主事件、又常伴着刷手机；副事件不会把 `canReply=false` 的主事件变成能回（上课看小说也不能回）。

**收益（`gain`）**：每个活动都有 `gain`（写进 `activity` 事件）和结构化效果（`enter` 一次性 / `perHour` 持续）：

| 类别 | 收益 |
|---|---|
| 吃饭（早/午/晚） | 饱腹 +0.8、血糖 +0.16、胰岛素 +0.28、多巴胺 +0.10、压力 −0.08；午/晚饭另加水合 +0.42 |
| 上课（上/下午） | **知识 +0.008/小时**、压力 +0.03/小时、多巴胺 −0.02/小时 |
| 自习 | **知识 +0.006/小时**、血清素 +0.02/小时、压力 +0.015/小时 |
| 写作业 | **知识 +0.007/小时**、压力 +0.02/小时 |
| 锻炼 / 散步 / 泡温泉 | 内啡肽、多巴胺、压力 −（详见 `world.js` 的 `gain`） |
| 游戏 / 上网 / 在家歇着 | 多巴胺 +、压力 − |
| 午休 / 睡觉 | 精力回、睡眠压力 −、压力 − |
| 副事件 | 见上表（知识也能从看小说里来一点） |

**知识（`knowledge`）**：放在 `body.inner.knowledge`（0~1，初始 0.10，不会自己掉），`snapshot.growth.knowledge` 对外可见。按现在的数值，一个上学日大约 +0.10：实测快进 7 天后 0.80–0.88（约第 9–10 天封顶 1.0）。数值在 `world.js` 各活动 `perHour.knowledge` 和 `overlays.js` `novel.perHour.knowledge`，改一个数就改速度。

**接口里看得到的地方**：`activity` 事件带 `gain` 与 `overlay`；`overlay` 事件（`kind: "start"`）；`GET /status` 的 `snapshot.world.overlay`（`{id,name,icon,from,until,minutes,active,gain}`）、`snapshot.growth.knowledge`、`snapshot.shareDrive / shareSrc`（分享欲及其来源小事件）；`proactive` 事件的 `shareKey / shareSource / meta.shareDrive`。

---

## 紧急悬挂 / 事件插入（`POST /directive`）——「你现在立刻给我去吃饭」

**语义分析不在这里**：以后由调用方（大模型）判断用户的话是不是在命令他去吃饭/睡觉/上课，翻译成一个结构体 POST 过来；系统只认结构体，不认语义。这和游戏、情绪、台词都是解耦的。

### 调用方 → 系统（请求结构体）

```json
{
  "action": "eat",                 // eat / sleep / class / study / homework / relax / gaming / internet / exercise / walk / hotspring / breakfast / lunch / dinner
  "activityId": "dinner",          // 可选：直接点活动 id（优先于 action，能精确到午饭/晚饭）
  "delayMin": 3,                   // 可选：几分钟后动身；不给就随机 1~6（以后按距离+交通方式算）
  "ttlMin": 120,                   // 可选：悬挂上限，超过这么久还没轮到执行就作废
  "reason": "用户让我现在去吃饭",    // 可选：写进事件给人看
  "source": "llm"                  // 可选：llm | user | script
}
```

`eat` / `sleep` 是**动态目标**：收到时先解析一次（10:04 收到 `eat` → 午饭），真执行时按当时的钟点再解析一次（挂过一节课 11:50 下课 → 还是午饭；再晚就变晚饭）。`class` → 上午/下午课看钟点；其余 action 一一对应 `world.js` 的活动。参数错（未知 action / 负数 delayMin 等）→ `400 { ok:false, error }`。

### 系统 → 调用方（处置结构体）

```json
{
  "ok": true, "accepted": true,
  "directive": {
    "id": "dir-0001", "action": "eat", "activityId": "lunch", "activity": "食堂吃午饭", "label": "去吃饭",
    "status": "pending",                 // pending（挂着/排定中）| done（已执行或已在进行）| expired（过期作废）
    "disposition": "suspended",          // scheduled（能打断，已排到 dueAt）| suspended（不能打断，先悬挂）| already（已经在做了）
    "receivedAt": "10:04", "delayMin": 3, "dueAt": "10:07", "dueInMin": 3,
    "ttlMin": 120, "remainingTtlMin": 120,
    "suspendedBy": { "kind": "anchor", "code": "class_am", "name": "上午上课", "until": "11:50" },
    "reason": "用户让我现在去吃饭", "source": "test",
    "startedAt": null, "until": null
  },
  "now": { "clock": "10:04", "activityId": "class_am", "activity": "上午上课", "canInterrupt": false }
}
```

### 规则（三条分支）

| 收到指令时 | disposition | 之后发生什么 |
|---|---|---|
| 已经在做目标活动 | `already` | 不插，返回里 `status: "done"` |
| 当前能打断：没在锚点里，且当前活动 `canReply !== false`（在家歇着 / 吃饭 / 上网 / 散步 / 路上…） | `scheduled` | 排到 `dueMin = 收到时刻 + delayMin`；到点打断当前活动，插入目标活动（时长按活动自然时长随机，截断到下一个锚点前；`sleeping` 直接睡到明天） |
| 当前不能打断：睡觉/上课/通勤锚点，或 `canReply=false` 的活动（午休/自习/开黑/锻炼/写作业） | `suspended` | 指令挂着；每个 tick 检查：挡路的活动结束后、`dueMin` 已到、且没超过 `ttlMin` → 立刻执行；**超 `ttlMin` 就 `expired` 作废** |

- 指令执行时 `activity` 事件带 `by: "directive"`、`directiveId`、`why: "听你的，去吃饭（用户让我现在去吃饭）"`，并同时发一条 `directive · started`。
- 规划器会避让：有悬挂指令快到点时，planner 新排的自由块会被**截断到 dueMin 之前**，到点就交给指令（不会被自己刚排的自习/开黑挡住）。
- 悬挂指令占「今天做过什么」的账：被叫去吃晚饭后，planner 不会再排第二顿晚饭。

### `directive` 事件

```json
{"type":"directive","kind":"accepted","disposition":"suspended","directive":{...},
 "detail":"dir-0001 eat→食堂吃午饭｜当前在「上午上课」不能打断，指令先悬挂，等结束了再执行（最多挂 120 分钟）"}
{"type":"directive","kind":"started","directive":{...},"detail":"执行指令 dir-0001：去吃饭（食堂吃午饭）→ 11:50–12:39｜原因：用户让我现在去吃饭"}
```
`kind`：`accepted`（收到）、`started`（执行）、`already`（已经在做）、`expired`（过期作废）。

---

## 语义判定（`semantics.js`）——「他这句话是什么意思」

和 `directive` 是一对：`directive` 把语义变成**动作**（去吃饭/去睡觉），`semantics` 把语义变成**情绪**（被夸开心、被骂委屈、被敷衍失落）。

**铁律：大模型只准返回「原因」，从固定表里选一个，绝对不能返回任何数字。** 开心涨多少、委屈涨多少、连发要不要递减、外向/高冷要不要放大缩小，全部由引擎自己算（表 + 人设旋钮 + 连发计数在 `semantics.js` 里，大模型碰不到）。不送 = 中性，行为与以前完全一致。

### 调用方 → 系统（请求结构体）

```json
{ "cause": "insult" }
```

就这一个必填字段。`cause` 只能从下面 14 个里选一个（也认中文别名，如 `"辱骂"`），或者 `"none"` 表示这句话没什么特别语气：

| cause | 含义 | 基准增减（强度 1，引擎表） |
|---|---|---|
| `insult` | 辱骂/贬低 | 开心 −0.28、委屈 +0.22、小脾气 +0.20、压力 +0.15、皮质醇 +0.12、安全感 −0.10、催产素 −0.08、血清素 −0.05 |
| `threat` | 威胁/绝交/分手 | 开心 −0.30、委屈 +0.28、安全感 −0.22、压力 +0.22、皮质醇 +0.16、小脾气 +0.12、泪水 +0.05 |
| `blame` | 责怪/抱怨 | 开心 −0.12、委屈 +0.12、小脾气 +0.08、压力 +0.08、安全感 −0.05 |
| `cold` | 敷衍/冷淡 | 开心 −0.08、委屈 +0.08、安全感 −0.06、催产素 −0.04 |
| `tease` | 调侃/玩笑 | 小脾气 +0.05、开心 +0.03、唤醒 +0.03 |
| `apology` | 道歉/哄 | 委屈 −0.14、小脾气 −0.12、安全感 +0.06、催产素 +0.05 |
| `praise` | 夸奖/认可 | 开心 +0.12、多巴胺 +0.10、安全感 +0.08、催产素 +0.06、血清素 +0.04 |
| `affection` | 示好/想念/喜欢 | 开心 +0.14、催产素 +0.14、安全感 +0.12、孤独 −0.12、多巴胺 +0.08、委屈 −0.08 |
| `care` | 关心/心疼 | 安全感 +0.12、催产素 +0.12、压力 −0.10、开心 +0.08、皮质醇 −0.05 |
| `thanks` | 感谢 | 开心 +0.08、催产素 +0.06、安全感 +0.05 |
| `request` | 使唤/请求 | 唤醒 +0.04、压力 +0.02 |
| `question` | 提问 | 唤醒 +0.02、开心 +0.01 |
| `greeting` | 打招呼 | 开心 +0.03 |
| `smalltalk` | 闲聊 | 开心 +0.02、催产素 +0.02 |

可选附带：`"source": "llm" | "rules"`、`"note": "一句纯文字说明"`（只写进事件给人看，不参与数值）。

**硬校验（违反就 `400 { ok:false, error }`，消息不处理、情绪不动）**：
- 任何位置出现数字（`intensity: 0.9`、`sentiment: -0.8`、`affect: { tears: 0.2 }`）→ 拒绝，报「大模型不能返回数字（发现 xxx）：数值全部由引擎掌握，只准从给定原因里选一个」；
- 不认识/多余的字段（如 `confidence`）、对象或数组值 → 拒绝；字段里只能出现 `cause`（等价 `act/action/reason/label/tag`，多个且不一致也拒绝）；
- 不在清单里的 `cause` → 拒绝并列出可选清单；`"none"` / `"中性"` / 空 = 中性。

### 引擎怎么算数字（全在 `semantics.js`，大模型不掺和）

| 系数 | 规则 | 用在哪 |
|---|---|---|
| 基准表 `CAUSES` | 上表，强度 1 的量 | 所有 cause |
| 同一原因连发递减 | × `max(0.30, 1/(1+0.30×(连续次数−1)))`；换了原因、或**距上次 > 30 分钟**归 1（夸多了会麻、骂多了也会麻；隔半天再骂一句不会被当成第 5 次） | 正负面都乘 |
| 持续聊天递减 | 正面 × `(0.35 + 0.65×chatScale)`，`chatScale = max(0.2, 1/(1+0.3×(这场聊天第几条−1)))`；负面不打折 | 正负面分开 |
| 人设旋钮 | 正面 × `(0.80 + 0.4×外向度)`；负面 × `(0.75 + 0.5×敏感度)`（豆包外向：正面 ×1.12、负面 ×0.90；DeepSeek 高冷：正面 ×0.84、负面 ×0.90） | 正负面分开 |
| 语气大类 `kind` | 四个 `neg` 类原因（`insult/threat/blame/cold`）**不享受「用户来搭话」的基础奖励**：不消委屈/小脾气、不加催产素/多巴胺/安全感、不降压，只让孤独降一点；其余原因照旧有基础奖励 | 基础评价（`emotion.js` 的 `tone:'neg'` 分支） |

### 两种送达方式

| 方式 | 用法 | 什么时候生效 |
|---|---|---|
| 随消息带 | `POST /user { "text": "...", "semantics": { "cause": "insult" } }`（也认 `verdict` / `analysis` / `meaning` 字段） | 能回复：基础「用户来搭话」评价之后立刻叠加；不能回复（上课/睡觉…）：判定存进 `pendingBlockedReply`，等下课/醒来「看到」消息时和基础评价一起施加 |
| 后补 | `POST /semantics { "text": "...", "semantics": { "cause": "insult" } }`（大模型判完再送） | 醒着且没卡消息：立刻施加，发一条 `reaction · semantic`；消息正被卡着/在睡：挂到那条消息上（`queued: true, queue: "pendingBlockedReply" | "sleep"`），再送一次覆盖之前挂的，看到时生效 |

### 系统 → 调用方（返回）

`POST /user` 多带 `semantics`（`{ neutral, cause, label, note, source, warnings }`）和 `semanticEffect`（`{ applied, deltas, scales }`，未带语义时为 `null`）。`POST /semantics` 返回 `{ ok, applied, queued?, neutral?, semantics, effect, desc }`；`effect.scales` = `{ chat, repeat, posPersona, negPersona }` 是引擎自己算出来的系数，方便调试。

事件上：`reaction`（`user_message` / `user_replied` / `blocked`）和 `emotion · deferred_message_seen` 带 `semantic`、`semanticApplied`、`semanticDeltas`，`detail` 后拼「听懂语气了：「辱骂/贬低」，同一原因连续第 2 次，力度 ×0.769｜开心 −0.19、委屈 +0.14…」。`GET /status` 多 `semantics: { appliedCount, last, queued }`。`GET /semantics` 返回说明书（原因清单、引擎规则、示例、被拒绝的示例）。

```json
// POST /user（骂，醒着，豆包外向）
{"ok":true,"canReply":true,
 "reaction":{"kind":"user_message","detail":"用户来搭话了：孤独骤降…｜听懂语气了：「辱骂/贬低」｜开心 −0.25、委屈 +0.21、小脾气 +0.19、压力 +0.14、皮质醇 +0.11、安全感 −0.09、催产素 −0.07、血清素 −0.04"},
 "semantics":{"neutral":false,"cause":"insult","label":"辱骂/贬低","note":"","source":"llm","warnings":[]},
 "semanticEffect":{"applied":true,"deltas":{"valence":-0.252,"security":-0.09,"dejection":0.209,"irritation":0.19,"stress":0.143,"cortisol":0.114,"oxytocin":-0.072,"serotonin":-0.045},
                   "scales":{"chat":0.85,"repeat":1,"posPersona":1.12,"negPersona":0.9}}}
```

---

## 记忆与连贯性（`journal.js` + `recall.js`）——「今天早上 6 点在干嘛」

目标：用户问「今天早上 6 点在干什么」「昨晚睡得好吗」「今天去网吧了吗」，角色要答得准，而不是瞎猜。
分成两层，和 `directives` / `semantics` 一样**面向接口**：大模型不读日志、也不编答案，只把用户的话翻成一个**查询结构体**，引擎去日志里查，返回一张**事实卡**。

### 1）日志层 `journal.js`：引擎自己记的账

`daemon.emit()` 每发一条事件就喂给 `journal.record(evt)`，按天写成 `mind/out/journal/YYYY-MM-DD.json`（`schema: "mind.journal.v1"`）：

```json
{
  "schema": "mind.journal.v1",
  "dateKey": "2026-12-17", "weekdayName": "周四", "season": "冬", "weather": "阴", "dayType": "weekday",
  "timeline": [
    { "id": "sleeping", "name": "在家睡觉", "placeId": "home", "place": "家",
      "fromMin": 0, "toMin": 141, "from": "00:00", "to": "02:21",
      "by": "anchor", "canReply": false, "carried": true, "since": "22:50" },
    { "id": "night_awake", "name": "半夜醒着", "placeId": "home", "place": "家",
      "fromMin": 141, "toMin": 156, "from": "02:21", "to": "02:36", "by": "disturbance", "canReply": true },
    { "id": "breakfast", "name": "在家吃早饭", "placeId": "home", "place": "家",
      "fromMin": 400, "toMin": 429, "from": "06:40", "to": "07:09", "by": "planner", "canReply": true, "planTo": "07:09" }
  ],
  "overlays": [
    { "id": "phone", "name": "刷手机", "fromMin": 400, "toMin": 415, "from": "06:40", "to": "06:55", "minutes": 15, "main": "breakfast" }
  ],
  "events": [
    { "clock": "02:21", "min": 141, "type": "disturbance", "kind": "wake", "text": "半夜迷迷糊糊醒了一下" },
    { "clock": "06:40", "min": 400, "type": "selfcare", "kind": "water", "text": "喝了杯水" }
  ],
  "meta": { "wake": "06:40", "wakeMin": 400, "night": { "bedClock": "22:50", "wakeClock": "06:40", "asleepMin": 454, "awakeMin": 15, "insomniaMin": 0, "awakenings": 1, "nightmares": 0, "dreams": 3, "quality": 0.95 } }
}
```

- **`timeline`**：当天**实际**的主活动区间，分钟精度、覆盖 00:00–24:00 无缺口。由 `activity` 事件开新段、收上一段；跨午夜睡眠在 00:00 记一条 `carried: true, since: "22:50"`（前一晚入睡时刻）；最后一个段 `toMin: null` 表示「还开着」（当前活动）。被指令打断/提前结束都按下一个活动开始的时刻如实收口，不用计划的 `until`。迟到的重复锚点（如 00:00 睡眠锚点过一会儿才补发）不会往回改已有区间。
- **`overlays`**：副事件区间（一边吃饭一边刷手机…），带 `main` 主活动 id。
- **`events`**：小事件，**只写人话摘要**（自己按 type/kind 写模板，不复用带 emoji/数值的 `detail`，也不存激素/数值）：做梦、噩梦惊醒（带 `scene`）、夜醒/失眠/忍住没发消息、感冒发病/发烧/吃药/好转/康复、自己加餐/喝水、主动发了条消息（带 `reason`）、收到用户消息（带 `userText`，不能回时写「当时正在上课，不能回」）、听到指令去做事、发消息没等到回复……
- **`meta`**：`wake`（起床时刻）、`night`（`sleep_report` 的昨夜小结：睡着/夜醒/失眠分钟、夜醒次数、噩梦/做梦次数、质量）。
- 规则：`--reset` / 全新开始时清空 `out/journal/`；正常重启续写当天；某天第一次写入时把前一天还开着的段收口到 24:00；纯 `weather` / `profile` 事件只更新日期天气元信息、不占 timeline。
- 调试：`GET /journal?date=YYYY-MM-DD` 直接看某天的原始日志（无记录返回 404 + `days` 列表）。

### 2）查询层 `recall.js`：结构体进，事实卡出

**请求** `POST /recall`：`{ "query": { ... } }`。按用户已拍板的**方案 A**，允许模型抄时间坐标（`clock` / `date` 字符串），**不允许出现任何数字**（数字/多余字段/未知枚举/非法时间 → 400），日期换算、日志查询、时间比较全归引擎。

| 字段 | 必填 | 说明 |
|---|---|---|
| `ask` | 是 | `status_at` / `timeline` / `did` / `happened` / `sleep` / `latest` |
| `day` | 除 `latest` 外必填 | `today` 今天 · `yesterday` 昨天 · `day_before` 前天 · `last_night` 最近一晚（今天早上已经醒了算今天，否则算昨天） · `date` 具体日期（要另给 `date`） |
| `date` | `day="date"` 时必填 | `"YYYY-MM-DD"`，引擎校验真实日期 |
| `clock` | `status_at` 必填 | `"HH:MM"` 24 小时制两位补零（如 `"06:00"`） |
| `from` / `to` | `timeline` 可选 | `"HH:MM"`，`from ≤ to` |
| `activity` | `did` 必填 | 活动枚举（见下） |
| `event` | `happened` 必填 | 事件枚举（见下） |

| ask | 用户大概在问 | 字段 | 引擎怎么答 |
|---|---|---|---|
| `status_at` | 「今天早上 6 点在干嘛」「昨下午 3 点你在哪」 | `day` + `clock` | 查当时主活动 + 地点 + 副事件；睡眠时段额外带整块睡眠的「前一晚 X 睡的，Y 醒」和这期间的小事件（噩梦/夜醒…）；附近 ±20 分钟的小事件 |
| `timeline` | 「今天都干了什么」「昨天下午 2 点到 6 点呢」 | `day`，可选 `from`/`to` | 当天/时段活动列表（事实里带所有段，answer 里忽略 <5 分钟的碎片、最多 16 段） |
| `did` | 「今天去网吧了吗」「今天上课了吗」 | `day` + `activity` | 当天有没有做过该类活动：`yes` + 时间段；没有就 `yes:false`「那天没去网吧」 |
| `happened` | 「昨晚做噩梦了吗」「今天吃药了吗」「今天主动给我发消息了吗」 | `day` + `event` | 当天有没有这类事件：`yes` + 时刻与摘要 |
| `sleep` | 「昨晚睡得怎么样」 | `day`（`last_night` / `yesterday` / `day_before` / `date`；不许 `today`） | 入睡时刻（可跨回昨晚）、醒来时刻、睡着总时长、夜醒次数/时长、噩梦/失眠/半夜发消息/忍住；`partial:true` 表示日志从当天 00:00 才开始（入睡时刻不可考） |
| `latest` | 「现在在干嘛」「刚才在忙什么」 | 无 | 用实时状态（`currentSnapshot`）说现在在哪干什么、顺便做什么 + 最近 90 分钟的主动/回复/自理小事 |

活动枚举（`did.activity`，带别名，映射到 `world.js` 的活动 id）：`class` 上课（上午+下午）· `study` 自习 · `homework` 写作业 · `sleep` 睡觉 · `nap` 午休 · `breakfast` 吃早饭 · `lunch` 吃午饭 · `dinner` 吃晚饭 · `meal` 吃正餐 · `eat` 吃东西 · `cook` 做饭 · `commute` 出门 · `exercise` 锻炼 · `walk` 散步 · `gaming` 打游戏 · `internet` 上网 · `net` 去网吧（打游戏+上网） · `relax` 在家歇着 · `hotspring` 泡温泉 · `laundry` 洗衣服 · `grocery` 买东西 · `club` 参加社团活动 · `call` 打电话 · `hangout` 和朋友出去玩 · `rest_sick` 养病 · `night_awake` 半夜醒着。

事件枚举（`happened.event`）：`nightmare` 做噩梦 · `dream` 做梦 · `insomnia` 失眠 · `night_wake` 半夜发消息 · `held_back` 半夜纠结要不要发消息 · `night_awake` 半夜醒着 · `cold` 感冒 · `cold_onset` 感冒了 · `cold_recovered` 感冒好了 · `medicine` 吃药 · `fever` 发烧 · `selfcare` 自己照顾自己 · `snack` 自己弄吃的 · `water` 喝水 · `proactive` 主动发消息 · `user_message` 收到用户消息 · `blocked` 收到消息却不能回 · `ignored` 发消息没等到回复 · `directive` 听用户指令去做事。

**返回**（`schema: "mind.recall.v1"`）：

| 字段 | 说明 |
|---|---|
| `resolved` | 引擎换算后的 `{ dateKey, weekdayName, clock? }`（模型写「今天」→ `"2026-12-17"`） |
| `found` | `true` 日志里有记录；`false` 没记录——看 `missing` / `note` |
| `yes` | 仅 `did` / `happened`：到底有没有 |
| `headline` | 一句话结论 |
| `facts` | 结构化事实数组：`activity`（`id/name/place/from/to/open/carried/since/overlays`）、`overlay`、`event`（`type/event/clock/text/scene?/userText?`）、`sleep`（`bedtime/wakeTime/asleepText/asleepMin/awakenings/nightmares/dreams/qualityText/partial`） |
| `answer` | 引擎拼好的中文事实句（可直接用，也可让对话模型照着润色） |
| `missing` | `no_log`（那天没日志）/ `future`（未来日期）/ `future_time`（今天还没到那个点）/ `no_record` / `no_sleep_data` / `null` |
| `note` | 给对话模型的提示：`found=true` 只能照 `facts` 说、不可补细节；`found=false` 直接说记不清，**不要编** |

```json
// POST /recall {"query":{"ask":"status_at","day":"today","clock":"06:00"}}
{"ok":true,"schema":"mind.recall.v1","ask":"status_at",
 "resolved":{"dateKey":"2026-12-17","weekdayName":"周四","clock":"06:00"},
 "found":true,
 "headline":"06:00 我在家睡觉",
 "facts":[{"kind":"activity","id":"sleeping","name":"在家睡觉","place":"家","from":"02:36","to":"06:40","open":false},
          {"kind":"event","type":"disturbance","event":"wake","clock":"02:21","text":"半夜迷迷糊糊醒了一下"}],
 "answer":"12 月 17 日周四 06:00，我在家睡觉（前一晚 22:50 睡的，06:40 醒）。这期间：02:21 半夜迷迷糊糊醒了一下。",
 "missing":null,"note":"found=true，只能照 facts 里的说法回答，不要补充 facts 里没有的细节。"}
```

```json
// POST /recall {"query":{"ask":"sleep","day":"last_night"}}
{"answer":"12 月 17 日周四那晚：22:50 睡的，06:40 醒，睡着约 7 小时 35 分，夜里醒 1 次共 15 分钟。整体睡得不错。", ...}
// POST /recall {"query":{"ask":"did","day":"today","activity":"class"}}
{"found":true,"yes":false,"answer":"没有，12 月 17 日周四那天没上课。", ...}
// POST /recall {"query":{"ask":"status_at","day":"date","date":"2026-12-10","clock":"06:00"}}
{"found":false,"missing":"no_log","answer":null,"note":"日志里没有 2026-12-10 的记录（日志从 2026-12-14 开始）。不要编造，直接说记不清了。"}
```

### 3）调用链路（以后接大模型就这三步）

1. 用户消息进来 → 调用方模型做一次分类（和事件悬挂/语义判定并列的第三个结构体），**只输出下面的 JSON，或 `none`**（这句话不是在问过去发生的事）：
   ```json
   { "query": { "ask": "status_at", "day": "today", "clock": "06:00" } }
   ```
   拿不准就 `none`；`GET /recall` 是说明书（枚举、字段、示例、硬规则）。
2. 有 query → `POST /recall` → 引擎校验并返回事实卡（或 400 说明哪里填错）。
3. 把 `answer` + `facts` + 原始问题一起给对话模型：`found=true` 按 facts 说、found=false 说记不清。`POST /recall` 本身不花任何模型调用，也可以被脚本直接调。

`GET /recall` 除了说明书还带 `journal: { days, firstDay, lastDay }`，能直接看到日志覆盖了哪些天。

---

## 主动说话的规律（不变）

> 下表数值是**中性人设**（`neutral`）的；换人设后阈值/速率/间隔/上限按上一节推导表变化，顺序和结构不变。

| 顺序 | reason | 触发条件 | 备注 |
|---|---|---|---|
| ⓪ | — | 当前活动 `canProactive=false` 或正在睡 | 直接不产生（上课/自习/开黑/锻炼/午休/写作业/睡觉期间静默） |
| ① | `deferred_reply` | 有 `pendingReplyCtx`（之前在不能回的活动里收到过消息） | 活动一结束立刻补回，不受冷却限制 |
| ② | `unanswered_followup` | 上一条发出 ≥240 分钟没回、未回 1–2 次、每轮只一次 | 温和试探一次 |
| ③ | `bored` | 无聊 ≥0.42（正在干没意思的事：坐着歇着/通勤/发呆，副事件会减无聊；干游戏/上网/上课→无聊消），概率随超出量递增（0.15/分钟），冷却 90 分钟；只在没在等回复时；被冷落时概率打折 | 白天闲着没事会来一句 |
| ④ | `longing` | 孤独 ≥0.55（沉默 ≈2h20m 后越过），之后概率递增（0.12/分钟）；被冷落时概率打折 | 最常见 |
| ⑤ | `share_state` | 生理/情绪/天气：饥饿 ≥74% / 口渴 ≥68% / 压力 ≥68% / 困意 ≥80% / 效价 ≥0.75 或 多巴胺 >0.72 / 内啡肽 ≥0.6 / 在哭 / 当天天气可分享（晴/小雨/雪/雷阵雨）；或**内容分享欲**：`shareDrive ≥0.45`（刚看了小说/动漫/电视攒出来的）；冷却 150 分钟，0.03/分钟；被冷落时概率打折 | 偶尔（生理状态 + 小事件内容两路来源，共用这一条通道） |

**没有「每天至少一条」的保底**：`forced`（清醒 5 小时没输出就必发）已经移除，所有触发都是概率事件 → **一整天一条不发是正常的**（冷落口径实测 7 天里有 2–4 天是 0 条），只有 `deferred_reply` 是确定会来的（欠着的回复优先还）。

克制规则：用户刚说完 70 分钟内不主动；两次对外输出间隔 ≥100 分钟（被无视过 ×(1+gapBackoff)，中性 = ×2 即 200）；每天 ≤4 条；连续 2 次没回 → 上限缩到 1 条/天（玻璃心人设 `retreatAfterUnanswered=1`，一次就缩；这只是上限不是保底）；睡觉不发。（以上为中性数值，人设见下一节。）

**被冷落折扣**（`ignoreDamp()`）：被无视 n 次后，`bored` / `longing` / `share_state` 的触发概率 × `1/(1+n)³`（1 次 ×0.125、2 次 ×0.037、3 次 ×0.016…）；用户一来消息 `unanswered` 归零，折扣立刻恢复 1。所以被冷落的人不会「机械地每天发一条」，而是越来越稀，隔几天偶尔才想起一次（实测冷落 7 天 4–6 条、最长间隔 1.7–2.6 天）。

`urgency`：`bored`=0.30+无聊×0.5（0.3–0.9）；`longing`=孤独值；`share_state`=突出的那个需求量（生理/天气）或 0.38–0.42 + 分享欲×0.35（小说/电视/动漫）；`unanswered_followup`=0.4；`deferred_reply`=0.85。

## 情绪反应（两个窗口 + 无聊）

**1）发出消息的等待窗口（`awaitingReply` 到 `ignoreAfterMin` 为止）**
自己发出消息后窗口打开，每 tick 随等待进度 `prog = 等待分钟 / 45` 连续变化，而不是到点才一次性受伤：

| 等待进度 | 期待 | 委屈 `dejection` | 安全感 | 说明 |
|---|---|---|---|---|
| 发出瞬间（prog 0） | 0.85 → 拉到 0.80 | 带着原来的值（只涨不落） | 起始值 | `appraiseBotSpoke` |
| prog 0.33（等 15 分） | ≈0.67 | ≈0.09 | 0.69 | 一点点失落 |
| prog 0.67（等 30 分） | ≈0.51 | ≈0.19 | 0.66 | 越来越等不到 |
| 45 分钟到点仍没回 | 落到 0.02 | +0.18 → ≈0.48 | −0.10 | `emotion · ignored`，`unanswered += 1`，小脾气 +0.12 |

**2）超时后还没回（`silenceMin`，`emotion · ignored` 之后继续）**
委屈目标从 0.42 起、随时间（over = 超时后过了几分钟）按 `0.42 + over/180×0.38`（封顶 0.82）慢慢爬，tau 100；小脾气 0→0.35；安全感目标 0.62→0.40（tau 240）；期待降到 0.05。**睡着时暂停**（不涨），但睡前的失落不会一觉全忘（睡眠中委屈 tau 480，约留 4 成到第二天）。例：22:45 被无视 dej 0.48 → 次日 06:45 仍 0.22 → 早上又一条 45 分没回 dej 0.48 → 08:30 0.49 → 09:00 0.52 慢慢加深。

**3）收到回复 / 收到用户消息**
- 之前被无视过（`unanswered>0` 或委屈 >0.3）→ `user_replied`：委屈 ×0.20、小脾气 ×0.30、孤独 ×0.25、安全感 +0.15、催产素 +0.25×k、多巴胺 +0.20×k、压力 −0.12（等得越久说明越在乎，detail 里会写「让人等了 N 分钟」）。
- 用户主动来说话 → `user_message`：孤独 ×0.25、委屈 ×0.30、小脾气 ×0.50、**无聊 ×0.25**、安全感 +0.10×k、催产素 +0.22×k、多巴胺 +0.15×k、压力 −0.10。

**4）持续聊天窗口（`state.chat`，`chatWindowMin = 12` 分钟）**
两条用户消息间隔 ≤12 分钟算同一场聊天，`count` 从 1 累加（隔超过 12 分钟自动新开一场）。同一场里第 n 条消息的开心加成 `k = 1/(1+0.3×(n−1))`（下限 0.2），并且聊天带来的催产素/多巴胺封顶 1.10（激素硬上限是 1.30）——所以连聊 10 条也不会「聊到爆满」：
`k`：1 → 0.77 → 0.63 → 0.53 → 0.45 → 0.40 → 0.36 → 0.32 → 0.29 → 0.27；催产素增量 0.22 → 0.17 → 0.14 → 0.12 → 0.10 → 0.09 → … → 0.06（实测连聊到第 5 条就顶到 1.10 不再涨）。孤独/委屈/无聊的「清零式」安慰不打折，只是「开心」递减。
窗口状态对外可见：`snapshot.timers.chat = { active, count, windowMin }`。

**5）无聊 `boredom`（0~1，初值 0.10）**
当前活动有多「有意思」决定它涨还是消（`stimulationNow()`：开黑 0.95 / 上网 0.85 / 锻炼 0.8 / 上课 0.7 / 自习 0.65 / 写作业 0.6 / 散步 0.55 / 吃饭 0.5 / 通勤 0.35 / 在家歇着 0.08 / 午休 0.45，副事件在跑 +0.20）：`目标 = 0.82 − 0.78×刺激`，涨 tau 25、消 tau 14；睡觉清空。所以「在家歇着」没副事件时目标 0.74，有手机/电视/小说时约 0.60，坐着通勤+看小说 0.39，开黑 0.08。超过 0.42 就能触发 `bored`；无聊也拉低效价（−0.12×无聊），`mood` 会显示「无聊」。睡觉、上课时 `canProactive=false`，不触发。

| 发生的事 | 情绪变化 | 生理联动 | 事件 |
|---|---|---|---|
| 用户来说话（醒着、能回） | 见上 3），按 chat count 递减 | 催产素/多巴胺 +（封顶 1.10）、压力 −0.10 | `reaction · user_message / user_replied` |
| 在不能回的活动里收到消息 | 暂不评价 | — | `reaction · blocked`（`canReply=false`） |
| 活动结束看到积压消息 | 孤独骤降、无聊 ×0.25、催产素 +0.22、多巴胺 +0.15（chat count 记 1） | 同上 | `emotion · deferred_message_seen` → `proactive · deferred_reply` |
| 自己发出消息 | 期待 = 0.85 | 催产素 +0.04 | `proactive` |
| 发出的消息 45 分钟没回 | 见上 1）2） | 催产素 −0.05、皮质醇 +0.04、压力 +0.05 | `emotion · ignored` |
| 睡醒 | 期待回落、委屈 ×0.7 | 精力 +0.10 | `emotion · wake` |

---

## 人设开关（`persona.js`）：把性格翻译成主动消息的频率

主动消息参数不再是一堆散装常数，而是由 **3 个 0~1 的旋钮**推导出来（`persona.js` 的 `derive()`）。三个旋钮各管一味、互不重叠，所以能拼出不同的人设，而不是「同一根音量条」：

| 旋钮 | 管什么 | 低（0） | 高（1） |
|---|---|---|---|
| `extroversion` 外向度 | 伸手的频率和力度：孤独/无聊阈值、触发速率、最小间隔、每日上限、追问等待 | 阈值高、节奏慢、上限 2 条、隔 2 小时以上才开口 | 阈值低、节奏快、上限 6 条、隔 1 小时就坐不住 |
| `sensitivity` 敏感度 | 碰壁之后怎么缩：多久算被无视、被无视后间隔拉长多少、被无视几次上限缩到每日 1 条 | 51 分钟才算被无视、被无视后 ×1.6、两次才缩 | 35 分钟就委屈、被无视后 ×2.7、**一次**就缩到每天最多 1 条 |
| `expressiveness` 表达欲 | 自我表露（`share_state`）的密度：分享概率、分享冷却 | 0.017/分、冷却 192 分 | 0.041/分、冷却 114 分 |

**预设**（`persona.preset`，命令行也可用中文名）：

| 预设 | 中文/别名 | 外向 E | 敏感 S | 表达 A | 画像 |
|---|---|---|---|---|---|
| `aloof` | 高冷 / 冷淡 | 0.10 | 0.30 | 0.15 | 阈值最高、隔 140 分才开一次口、每天最多 2 条；被无视不太往心里去；几乎不分享 |
| `introvert` | 内向 / 社恐 | 0.25 | 0.70 | 0.30 | 阈值高、每天最多 3 条、隔 125 分；被无视一次（≥0.7 算玻璃心）上限立刻缩到 1 条/天，再开口要等 5 小时 |
| `neutral` | 中性 / 平衡 | 0.50 | 0.50 | 0.50 | 除移除了 `forced` 保底外，与引入人设之前的数值完全一致（逐键相等） |
| `extrovert` | 外向 / 社牛 | 0.80 | 0.30 | 0.75 | 阈值低（沉默 1.4h 就想人）、每天最多 5 条、隔 70 分；被无视后 3 小时又来试探；爱分享 |
| `clingy` | 黏人 / 粘人 | 0.82 | 0.85 | 0.80 | 频率/上限同外向，但玻璃心：35 分钟没回就委屈，被无视**一次**上限就掉到 1 条/天 |

**推导公式与各预设落点**（`e = 2(E−0.5)`、`s = 2(S−0.5)`；0.5 时每个公式都退回旧值）：

| 旋钮 | 参数 | 公式 | 高冷 | 内向 | 中性 | 外向 | 黏人 |
|---|---|---|---|---|---|---|---|
| E | `lonelinessTrigger` | 0.55 − 0.20e | 0.71 | 0.65 | 0.55 | 0.43 | 0.42 |
| E | `longingRatePerMin` | 0.12×(0.6+0.8E) | 0.082 | 0.096 | 0.12 | 0.149 | 0.151 |
| E | `boredThreshold` | 0.42 − 0.16e | 0.55 | 0.50 | 0.42 | 0.32 | 0.32 |
| E | `boredRatePerMin` | 0.15×(0.6+0.8E) | 0.102 | 0.12 | 0.15 | 0.186 | 0.188 |
| E | `dailyCap` | round(2 + 4E) | 2 | 3 | 4 | 5 | 5 |
| E | `minGapMin` | 100 − 50e | 140 | 125 | 100 | 70 | 68 |
| E | `minGapAfterUserMin` | 70 − 25e | 90 | 83 | 70 | 55 | 54 |
| E | `followupAfterMin` | 240 − 90e | 312 | 285 | 240 | 186 | 182 |
| S | `ignoreAfterMin` | 45 − 15s | 51 | 39 | 45 | 51 | 35 |
| S | `gapBackoff` | 2S（被无视后最小间隔 ×(1+gapBackoff)） | 0.6 | 1.4 | 1.0 | 0.6 | 1.7 |
| S | `retreatAfterUnanswered` | S≥0.7 → 1，否则 2 | 2 | 1 | 2 | 2 | 1 |
| A | `shareChancePerMin` | 0.03×(0.4+1.2A) | 0.017 | 0.023 | 0.03 | 0.039 | 0.041 |
| A | `shareCooldownMin` | 150×(1.4−0.8A) | 192 | 174 | 150 | 120 | 114 |
| E | `nightReach` | clamp01((E−0.35)/0.55)（半夜纠结/发 `night_wake` 的倾向；0 = 完全不纠结） | 0 | 0 | 0.27 | 0.82 | 0.85 |

设计上刻意留的几处「非线性」：

1. **中性是恒等变换**：0.5/0.5/0.5 逐键等于旧值（含 `gapBackoff=1` → 被无视后 ×2、`retreatAfterUnanswered=2`），所以调人设不会偷偷改变默认行为。唯一对所有人生效的公共改动是移除了 `forced` 每日保底。
2. **外向度是双重加速**：阈值降低 + 速率提高同时发生。外向的思念 1.4 小时就来、过线后每分钟触发概率也更高，所以不是「中性×1.5」，而是「秒回口径 2.0 → 5.0 条/天、上限 2 → 5」。
3. **上限和节奏一起动**：`dailyCap`、`minGap`、`minGapAfterUser`、`followupAfterMin` 都由 E 推出，所以每个人设的「天花板」不同（2/3/4/5 条）。
4. **敏感度不碰热恋期，只碰碰壁后**：`ignoreAfterMin`/`gapBackoff`/`retreatAfterUnanswered` 只在「没等到回复 / 被无视」时生效。于是「外向」和「黏人」在秒回时几乎一样（都是 5.00），但黏人被冷落一次上限就缩到 1 条，外向要连被无视两次才缩。
5. **表达欲基本不改总量，只改内容构成**：`share_state` 多寡而已，所以外向的主动消息里「分享」占比更高。
6. **被冷落时人设会被磨平**：`unanswered` 攒起来后所有人都被冷落折扣压到「偶尔才冒一句、可以整天不发」——人设拉开差距的是「用户有来有回」时的频率，用户越冷，大家越像。

**怎么切人设**（优先级从高到低）：

1. 命令行 `--persona=introvert`（或 `.\run.ps1 -Persona 外向`）——整套换预设，连 config 和档案里的都不看；
2. `config.json` 的 `persona` 数字旋钮：`{ "preset": "extrovert", "sensitivity": 0.9 }` → 预设打底，只改写了的旋钮（标成 `custom`）；
3. `config.json` 的 `persona.preset`（也接受 `"persona": "introvert"` 这种字符串写法）；
4. **档案默认人设**：`profile.js` 里每份档案带一个 `persona`——`doubao`（豆包 AI 女）= `extrovert` 外向，`deepseek`（DeepSeek AI 男）= `aloof` 高冷。不写 `persona` 配置、也不传 `--persona` 时就走这个；
5. 都没有 → `neutral`。

还想单项微调：直接在 `config.json` 顶层写推导键（如 `"dailyCap": 6`）会覆盖人设推导结果；`config.json` 平时只有 `profile` 和 3 个与人设无关的键（`chatWindowMin` / `dailyCapIgnored` / `boredCooldownMin`）。

对外可见：`GET /status` 顶层 `persona = { preset, name, dials, derived, presets }`（完整推导结果 + 全部预设）；每个事件里的 `snapshot.persona = { preset, name, dials }`；`proactive.meta.persona` 记录是哪个人设发的。

**实测：5 人设 × 4 种用户口径（各 7 天，12-14 周一 ~ 12-20 周日，`--scale=9000 --tickms=25`，同一口径共用同一份模拟用户随机种子；已移除 `forced` 保底，含分享欲）**

| 人设 | 冷落 ghost | 秒回 instant | 正常好友 normal | 忙人 busy | 每日最多 | 冷落期 0 条的天数 | 落在 23:00–06:00 |
|---|---|---|---|---|---|---|---|
| 高冷 aloof | 0.71 | 2.14 | 2.86 | 1.57 | 3 | 3 / 7 | 0 |
| 内向 introvert | 0.71 | 3.29 | 3.43 | 1.29 | 4 | 2 / 7 | 0 |
| 中性 neutral | 0.71 | 3.86 | 3.86 | 1.57 | 4 | 3 / 7 | 0 |
| 外向 extrovert | 0.86 | 5.00 | 5.00 | 1.86 | 6（补回压在 5 条/天时溢出 1 条） | 2 / 7 | 0 |
| 黏人 clingy | 0.86 | 5.00 | 4.86 | 1.57 | 5 | 1 / 7 | 0 |

（单位：条/天，7 天平均。）读法：
- **秒回**（用户从不主动开口，最能干净地看出人设）：2.1 → 5.0 单调递增，顺序高冷 < 内向 < 中性 < 外向 ≈ 黏人，正好落在各自的 `dailyCap` 附近（有来有回时每天的思念/无聊仍足够把上限填满，所以这条口径里几乎每天都有）；
- **正常好友**：2.9 → 5.0，顺序基本一致但被稀释——这口径里变成 `deferred_reply` 补回的积压消息每条人设都有 9–12 条（用户白天发的消息撞上他上课/自习），这部分是用户驱动的、与人设无关；
- **冷落**：没有保底——5 个人设 7 天总共只有 5–6 条、**其中 1–3 天是 0 条**，最长 2.2–3.4 天不发一条；第 1 天还会主动（思念 + 追问一次，也可能是刚看完小说/动漫的分享），之后被冷落折扣压到偶尔才想起；
- **忙人**：1.3–1.9 条/天，差异大体落在随机波动内（7 天样本小）；
- 所有组合都没有一条落在睡眠时段。

**实测：两份档案 × 默认人设 × 4 种用户口径（各 7 天，12-14 ~ 12-20，`--scale=9000 --tickms=25`，`--profile=doubao|deepseek`，不传 `--persona`；`config.json` 已去掉 `persona`）**

| 档案（默认人设） | 冷落 ghost | 秒回 instant | 正常好友 normal | 忙人 busy | 单日最多 | 0 条天数（冷落） | 落在 23:00–06:00 |
|---|---|---|---|---|---|---|---|
| 豆包 AI（`extrovert` 外向，每日上限 5） | 0.86（6 条：2,1,1,0,1,1,0） | 4.86（34 条，每天 4–5） | 4.57（32 条，最多 6） | 2.00（14 条） | 6（补回溢出 1 条） | 2 / 7 | 0 |
| DeepSeek AI（`aloof` 高冷，每日上限 2） | 0.71（5 条：2,1,0,0,0,1,1） | 2.00（14 条，每天正好 2） | 2.86（20 条，最多 4） | 1.14（8 条） | 4（补回溢出 2 条） | 3 / 7 | 0 |

原因分布：豆包 ghost `longing 3 / bored 2 / unanswered_followup 1`，instant `longing 20 / bored 7 / share_state 7`，normal `longing 11 / deferred_reply 9 / share_state 7 / bored 3 / unanswered_followup 2`，busy `longing 5 / unanswered_followup 5 / deferred_reply 2 / share_state 1 / bored 1`；DeepSeek ghost `longing 4 / unanswered_followup 1`，instant `longing 9 / share_state 5`，normal `deferred_reply 10 / longing 5 / unanswered_followup 4 / share_state 1`，busy `unanswered_followup 3 / longing 2 / deferred_reply 2 / bored 1`。

读法：
- 同一口径下外向 vs 高冷差距明显：秒回 4.86 vs 2.00（高冷每天卡着 2 条上限、从不超），正常好友 4.57 vs 2.86，忙人 2.00 vs 1.14；冷落时两者差不多（0.86 vs 0.71）——都被冷落折扣压到偶尔才冒一句，豆包仍会因无聊冒 2 条、DeepSeek 只有思念和一次追问；
- 高冷在「正常好友」下也会超每日上限（2.86、单日 4 条），超出的全是 `deferred_reply`（用户白天在他上课/自习时发的消息，下课补回）——这是已知的「补回不占限额」漏洞，对上限低的人设影响更大（见 TODO）；
- 没有一条落在 23:00–06:00；`/status` 的 `persona.preset` 实测为 doubao→`extrovert`、deepseek→`aloof`。


## 角色档案（`profile.js`）

身份层，管「这个人是谁」，和 `persona.js`（说话节奏旋钮）互不影响。当前两个档案：

| id | 名字 | 性别 | 称呼 | 年龄 | 生日 | 身高 | 体重 | 血型 | 属性标签 | 生理期 |
|---|---|---|---|---|---|---|---|---|---|---|
| `doubao`（默认） | 豆包 AI | 女 | 她 / 她的 | 24 | 2002-08-08 | 165cm | 50kg | A | 温和、好奇、爱吃 | 有（28 天周期，前 5 天经期） |
| `deepseek` | DeepSeek AI | 男 | 他 / 他的 | 26 | 2000-03-14 | 178cm | 66kg | O | 理性、话少、爱钻研 | 无（`cycle: null`） |

- **生理期**（只有 `doubao` 有，纯日期计算、无状态）：周期 28 天，`anchorDate: 2026-12-01` 是周期第 1 天（经期第一天）。每天按日期算 `cycleAt()` → `{ day, cycleDays, periodDays, phase, phaseLabel, isPeriod }`，`phase` 分 `menstrual`（1–5 天）/ `ovulation`（13–16 天）/ `premenstrual`（26–28 天）/ `follicular` / `luteal`。
- **对身体的轻微刺激**（每天换日时施加一次，`cycleEffects()`）：经期 压力 +0.05、血清素 −0.05、内啡肽 −0.03、精力 −0.02；经前 压力 +0.03、血清素 −0.03；排卵期 多巴胺 +0.03、血清素 +0.02。换日时发一条 `type: "profile", kind: "cycle"` 事件（`detail` 写「她在经期第 2 天：…」），`snapshot.profile.cycle` 随时能看。男性档案什么都不施加、不发事件。
- **对外可见**：`GET /status` 顶层 `profile`；每条事件里的 `snapshot.profile`（`{ id, name, displayName, gender, genderLabel, pronouns, age, birthday, heightCm, weightKg, bloodType, traits, cycle }`）。
- 档案**不写进存档**，但自带一个**默认人设** `persona`（豆包 = `extrovert` 外向、DeepSeek = `aloof` 高冷），换 `--profile` 就整套换性格；`--persona` / `config.json` 的 `persona` 仍可临时覆盖它。换 `--profile` 重启立即生效，旧存档里已经施加过的周期刺激不会回滚。
- 档案的 `persona / personaLabel` 也出现在 `GET /status` 顶层 `profile` 和 `snapshot.profile` 里（只读展示）。
- 加新角色：在 `PROFILES` 里加一项（`gender: 'male' | 'female'`，女性给 `cycle`，男性 `cycle: null`），在 `ALIASES` 里补个名字即可。

## 参数（`mind\config.json`）

`config.json` 里现在只放角色档案和与人设无关的键（人设默认跟档案走）；其余主动消息参数由人设旋钮推导（见上一节），也可以写到顶层手动覆盖。

| 键 | 默认 | 含义 |
|---|---|---|
| `persona` | 不写（走档案默认） | 人设：`preset` + 可选数字旋钮 `extroversion` / `sensitivity` / `expressiveness`；不写时用档案的默认人设（豆包 = 外向、DeepSeek = 高冷） |
| `profile` | `"doubao"` | 角色档案：`doubao`（豆包 AI，女，带生理期）/ `deepseek`（DeepSeek AI，男），也认中文名；命令行 `--profile` 优先级更高 |
| `chatWindowMin` | 12 | 持续聊天窗口：两条用户消息间隔 ≤ 该分钟数算同一场聊天（开心递减计数） |
| `dailyCapIgnored` | 1 | 退缩后的每日上限（被连续无视 `retreatAfterUnanswered` 次后生效） |
| `boredCooldownMin` | 90 | 因无聊主动开口的冷却 |

由人设推导、也可在顶层手写覆盖的键（中性的值 = 旧默认值）：

| 键 | 中性 | 含义 | 来源旋钮 |
|---|---|---|---|
| `minGapMin` | 100 | 两次对外输出最小间隔 | E |
| `minGapAfterUserMin` | 70 | 用户刚说完话后的静默期 | E |
| `dailyCap` | 4 | 每天最多主动条数 | E |
| `ignoreAfterMin` | 45 | 发出去多久没回算「被忽略」 | S |
| `gapBackoff` | 1.0 | 被无视过：最小间隔 ×(1+gapBackoff) | S |
| `retreatAfterUnanswered` | 2 | 连续被无视几次后上限缩到 `dailyCapIgnored`（1 条/天；只是上限，不是保底） | S |
| `followupAfterMin` | 240 | 被忽略后多久允许温和追问（每轮未回只一次） | E |
| `lonelinessTrigger` | 0.55 | 孤独阈值（中性 ≈ 沉默 2h20m 越过） | E |
| `longingRatePerMin` | 0.12 | 过阈值后每分钟触发概率系数 | E |
| `shareChancePerMin` | 0.03 | 状态突出时每分钟触发概率 | A |
| `shareCooldownMin` | 150 | 状态分享冷却 | A |
| `boredThreshold` | 0.42 | 无聊阈值，超过后才会想主动找人说话 | E |
| `boredRatePerMin` | 0.15 | 超过阈值后每分钟触发 `bored` 的概率系数 | E |

另有一条不在配置里、对所有人设一样的硬规则：**被冷落折扣** `× 1/(1+unanswered)³`（见上一节「主动说话的规律」）。没有 `forced` 保底了，所以 `hardMaxSilenceMin` 已删除。

作息锚点、候选活动、打分——在 `planner.js`；地点、物品、活动、能不能回消息、进活动时的身体效果——全在 `world.js`。

---

## 本次实测记录（真实时间 tick 驱动，×600 / ×1200 倍速）

> 按时间顺序追加。#1–#25 是当时的版本；其中提到的 `forced` 每日保底在 #28 已移除，#26/#27 两张频率表已按移除后的版本重测。

| # | 场景 | 结果 |
|---|---|---|
| 1 | 周三 14:00 启动 | 立刻进入 `activity · class_pm` 下午上课 @ 学校（canReply=false）；`/status` 顶层 `canReply=false, replyBlock.code=class_pm`，`world.activity` 显示 `since 14:00 until 16:40` ✅ |
| 2 | 15:00 上课中 `POST /user`「在干嘛」 | 返回 `{"ok":true,"canReply":false,"replyBlock":{"code":"class_pm",…},"queued":true}`；事件 `reaction · blocked`；**没有**任何主动事件 ✅ |
| 3 | 16:40 到点 | 自动切 `activity · exercise` 操场锻炼 @ 操场（❌❌），进效果「内啡肽 +0.18、肾上腺素 +0.15、出汗」✅ |
| 4 | 17:40 到点 | `activity · dinner` 食堂吃晚饭 @ 食堂（✅✅）→ `deferred_message_seen`（看到 15:00 那条消息）→ `proactive · deferred_reply`「之前 15:00 用户来过消息，当时正在下午上课，没法回；现在结束了，想回他」urgency 0.85 ✅ |
| 5 | 18:40 自由时段 | 压力不高 → 选 `study` 图书馆自习（❌❌）；20:00 再 `POST /user` → `canReply=false, code=study, queued=true`；21:00 切 `commute_night` 回家路上（✅）→ 补回 `deferred_reply`（"当时正在图书馆自习"）✅ |
| 6 | 21:20 → 22:30 → 23:30 | `homework` ❌ → `relax` ✅ → `sleeping` 在家睡觉 @ 家（❌❌，躺下）；整夜无主动事件 ✅ |
| 7 | 次日 06:00 | 生理自己醒（`emotion · wake`）→ `activity · breakfast` 在家吃早饭 @ 家（✅）→ 接着正常产生 `unanswered_followup` 主动动机 ✅ |
| 8 | 周六 13:50 启动（`--weekday=6`） | 14:00 自由时段按状态挑 `walk` 操场散步（✅✅）→ 主动 `forced` → 17:00–18:00 又是 `walk` → 18:00 `dinner` @ 食堂 → `unanswered_followup`；周末日程生效 ✅ |
| 9 | 之前的规律（×300/×600/×2400） | `longing` 2.5–3.5h、被无视→委屈→4h 一次试探→降为 1 条/天、5h 保底、4.7 天无人回复每天 1–2 条且 0 条落在睡眠时段、重启从存档恢复 —— 全部仍成立 ✅ |
| 10 | 冬 + 雪：`--date=2026-12-25 --weather=snow --clock=13:50 --scale=1200`（周五，冬） | 14:10 `weather` 事件「2026-12-25 周五 · 冬 · 🌨️下雪 -2~2℃」→ `class_pm` 上课 ❌ → 16:50 **`exercise` 被替换成 `study` @ 图书馆**（detail「🌨️下雪，室外的「操场锻炼」改成了「图书馆自习」」）→ 17:50 `dinner` ✅ 补发 `forced` → 21:10 路上 ✅ → 21:30 `homework` ❌ → 22:30 `relax` ✅ → **23:10 `sleeping`**（冬天提前到 23:00 睡）→ 次日 00:10 `weather` 换日 → **06:30 `wake` + `breakfast`**（冬天 6:30 起）→ 周末日程 ✅ |
| 11 | 夏：`--date=2026-07-15 --clock=05:20 --scale=1200`（周三，夏） | 05:40 就到 `weather`（夏 · 🌧️小雨 28~35℃）+ `breakfast`（比基准早 20 分钟起）→ 08:00 `class_am`；天气确定性验证：同一日期两次生成完全一致；全年 365 天天气分布：冬雪 25/90、夏雷阵雨 12/92、春无雪（0.02 权重约 0 天）✅ |
| 12 | 雨天周末下午：`--date=2026-07-18 --weather=rain --clock=13:50` 与 `2026-12-19`（周六） | 旧版固定选 `relax` 的逻辑已换成 planner：下雨时户外项被 `ok()` 排除 ✅ |
| 13 | 自主日程：冬周一 `--date=2026-12-21 --clock=16:30 --scale=1200` | 16:50 下雪 → 自己决定 `study` 图书馆自习（"想看点书，去图书馆"）→ 18:10 `dinner`（"晚饭时间，饥饿 71%"）→ 19:10 `homework`（"作业还没动，趁早写掉"）→ 20:50 `relax`（"没什么事，在家瘫一会儿"）→ 21:50 `study` 被截断到 23:00 前 → 23:10 睡觉锚点 ✅ |
| 14 | 自主日程：冬周二 `--date=2026-12-22 --clock=16:30` 同一状态 | 16:50 `exercise` 操场锻炼（"坐了一天，想动一动"）→ 17:50 `dinner` → 18:50 `study` → 19:50 `homework` → 21:30 `relax` → 22:50 `internet`（"不想动脑，去网吧刷会儿网页"）→ 23:10 睡觉锚点；**与周一完全不同** ✅ |
| 15 | 自主日程：冬周六 `--date=2026-12-19 --clock=07:20 --scale=1200` | 07:40 `study` → 09:00 `breakfast`（周末晚点吃）→ 09:40 `study` → 11:00 `lunch` → 12:00 `exercise` → 13:00 `nap` → 13:40 `relax` → 14:40 `walk` → 15:20 `gaming` → 16:20 `relax` —— 一天十来个决定，全是现场挑的，周末不再有空档 ✅ |
| 16 | 指令·锚点悬挂：周一 `--clock=10:00 --scale=300` 上课中 `POST /directive {action:"eat"}` | 返回 `disposition:"suspended", suspendedBy:{kind:"anchor", code:"class_am", until:"11:50"}`；11:50 下课立刻 `activity lunch by=directive`「听你的，去吃饭（用户让我现在去吃饭）」+ `directive started` ✅ |
| 17 | 指令·排定打断：`--clock=18:10 --scale=300`，19:15 正在 `dinner` 时 `POST {action:"sleep", delayMin:2}` | 返回 `disposition:"scheduled", dueAt:"19:17"` → 19:20 `activity nap by=directive`（晚饭被截断，去午休）；随后在 nap 里 `POST {action:"dinner"}` → `suspended by activity 回家午休 until 20:07` → 20:10 午休结束执行 `dinner by=directive` ✅ |
| 18 | 指令·已在做：20:10–20:52 正在 `dinner` 时再 `POST {action:"dinner"}` | 返回 `disposition:"already", status:"done"`，不重复插 ✅ |
| 19 | 指令·过期 + 参数错：上课中 `POST {action:"walk", ttlMin:6}`；再 `POST {action:"fly"}` | 6 分钟 TTL 过了在 10:15 发 `directive · expired` 作废；`action:"fly"` 返回 400 `未知的 action` ✅ |
| 20 | 生活规律（`--scale=300 --ff=11520`，四季各从周一起 8 天，共 28 个完整天） | `lifecheck.js` 全部 0 硬伤：夜睡 6.7–7.8h、起 06:00–06:40、睡 22:50–23:20、每天早中晚三餐、最长挨饿 ≤6.5h、无 00:00–05:30 活动、上课都在白天，退出码 0 ✅ |
| 21 | 事件叠加：冬 2026-12-14 快进 3 天，查 `overlay` 事件与 `activity.overlay` | 33 次副事件：刷手机 9 / 看小说 11 / 看动漫 10 / 看电视 3；`class_am→看动漫(14m)`、`lunch→看小说(22m)`、`dinner→看动漫(28m)`、`study→刷手机(19m)`、`sleeping/nap` 无副事件；校验副事件区间都落在主事件内、上课/午休无手机、看电视只在吃饭/歇着 → **0 违规** ✅ |
| 22 | 收益·知识：同上 3 天 / 各季 8 天后的 `body.inner.knowledge` | 初始 0.10 → 3 天 0.40 → 7 天 0.80–0.88（约 +0.10/上学日），封顶 1.0；同时 4 季 `lifecheck` 仍全部 0 硬伤 ✅ |
| 23 | 生存与生物钟体检（四季各 --ff=11520，共 28 完整天）：夜睡/清醒时长、三餐、最长未进食、needs 极值 | 夜睡 夏 6.0–6.7h / 秋 6.5–7.3h / 春 6.5–7.5h / 冬 6.7–7.8h，统一 6:00–6:40 起、22:50–23:20 睡；最长清醒 16.2–17.3h，最长未进食 12.1–12.9h（都是晚饭→次日早饭），28 天无一缺餐、无深夜活动；hunger/thirst 只在醒来/饭前封顶 1.0 立即恢复，stress ≤0.54、energy ≥0.42、sleepiness ≤0.71，无越界 ✅ |
| 24 | 主动消息（周六 2026-12-19 12:00 起 ×900，模拟用户每条都回） | 4 条：12:15 `forced`（冷启动保底）→ 17:00 `longing`（relax+tv 无聊 0.48 孤独 0.73，等 4h45m）→ 20:00 `longing`（上网+小说）→ 22:30 **`bored`**（relax+刷手机 无聊 0.577，motive「有点无聊：正在在家自由时间（已经 15 分钟）…」）✅ |
| 25 | 情绪窗口（周一 08:30 起 ×900，共 28 sim 小时；第 3 条主动消息故意不回，次日 09:00 才回；次日午饭连聊 10 条） | **等待窗口**：22:00 发→22:15 dej 0.09/期待 0.67/安全感 0.69→22:30 dej 0.19/期待 0.51/0.67→22:45 超时 dej 0.48 → 夜里睡着 dej 慢慢回落到 0.19 → 06:45 醒来 `unanswered_followup`（还带着 0.22 委屈）→ 07:30 再次超时 dej 0.49 → 08:30 0.49 → 09:00 0.52（慢慢加深）✅；**连聊 10 条**：count 1→11，加成 0.22→0.06 递减，催产素 0.65→1.10 封顶、多巴胺 0.73→1.10 封顶，不会爆表 ✅ |
| 26 | 主动消息频率（中性人设、已移除 `forced` 保底、含分享欲）：5 种「模拟用户」口径 × 7 模拟天（12-14 周一 ~ 12-20 周日），`--scale=9000 --tickms=25`（3.75 分/tick，一天 9.6 秒） | 见下表：冷落 5 条/7 天（其中 3 天 0 条、最长 2.0 天不发）；秒回 3.9 条/天；正常好友 4.0 条/天；忙人 1.6 条/天；话痨 4.9 条/天（最多一天 6 条）；0 条落在 23:00–06:00 ✅ |
| 27 | 人设旋钮：5 人设（高冷/内向/中性/外向/黏人）× 4 口径（冷落/秒回/正常好友/忙人）× 7 模拟天，同一口径共用同一随机种子（已移除 `forced`，含分享欲） | 见人设章节表：秒回 2.14→5.00 条/天（单调）、正常好友 2.86→5.00、冷落 0.71–0.86 条/天且各有 1–3 个 0 条天、忙人 1.29–1.86；顺序高冷<内向<中性<外向≈黏人；0 条夜间 ✅ |
| 28 | 移除「每天至少 1 条」的保底（`forced` / `hardMaxSilenceMin` 删除；被冷落时无聊/思念/分享改为概率打折 `1/(1+unanswered)³`，不再被 `unanswered===0` 封死） | 复测见 #26/#27：**出现整天 0 条的日子**（中性冷落 7 天：2,0,1,1,1,0,0，最长间隔 2906 分钟 = 2.0 天）；有来有回时仍自然到上限（中性秒回 3–4、正常好友 4–5）；无 0 条落在睡眠时段；无新增硬伤 ✅ |
| 29 | 分享欲（小事件专属，`shareDrive`）：看小说 `+1.4/h`、看动漫 `+1.1/h`、看电视 `+0.9/h`、刷手机不涨；阈值 0.45；并入 `share_state` 同一通道（`shareSource: "content"`、`shareKey: novel/anime/tv`） | 20 组 × 7 天仿真里 `share_state` 共 46 条，其中内容分享 20 条（小说 12、动漫 8、电视 0——电视本身出现少且增速最低）；例子：12:07 `anime` drive 0.468「刚在看动漫，有段剧情挺想讲的」、13:52 `novel` drive 0.58；总量对比加入前基本不变（中性 5 口径 5/27/28/11/34 vs 6/28/29/11/34），说明没有另开一条触发线把频率顶上去；0 夜间 ✅ |
| 30 | 角色档案 `profile.js`：`deepseek`（男）/ `doubao`（女，带 28 天生理期）；`--profile` / `config.json` 切换；`/status` 顶层与 `snapshot.profile` 可见 | `/status`：doubao → `gender: female, cycle: {day:14, phase:'ovulation'}`，deepseek → `gender: male, cycle: null`；8 天快进 as doubao：`profile/cycle` 事件按换日触发（12-14 日历日算到 d14 排卵期，12-15 d15、12-16 d16 各一条），共 6 条主动消息、无报错、无 crash；男性档案 0 条 cycle 事件 ✅ |
| 31 | 活动扩充：地点 8→11（新增超市/社团活动室/咖啡馆）、主活动 18→24（新增做饭/洗衣服/超市买东西/社团活动/给朋友打电话/和朋友去咖啡馆）、副事件 4→5（听歌）、社交需求放慢衰减（`physio-core` `social` /900→/2880）；`lifecheck.js` 把 `cook` 按时间算作午/晚饭 | 冬 14 天快进（12-14~12-27）：`lifecheck` 0 ❌，三餐齐全、夜睡 7.8h、最长挨饿 5.3h；新活动分布：call 8、club 5（隔天以上）、grocery 5、laundry 4、cook 4、hangout 1；副事件 music 51 / phone 49 / novel 48 / anime 18 / tv 14；社交活动把 `social` 补回、`socialNeed` 不再每天封顶 100%；`share_state` 内容分享正常（novel 1）✅ |
| 32 | 档案默认人设：`profile.js` 每份档案加 `persona`（豆包 = `extrovert` 外向 / DeepSeek = `aloof` 高冷），`config.json` 删掉 `persona`；优先级 `--persona` > `config.json` 的 `persona` > 档案默认 > `neutral`；`/status` 的 `profile` 加 `persona/personaLabel` | 2 档案 × 4 口径 × 7 天（12-14~12-20，`--profile=...` 不传 `--persona`）：豆包 冷落 0.86 / 秒回 4.86 / 正常 4.57 / 忙人 2.00；DeepSeek 冷落 0.71 / 秒回 2.00 / 正常 2.86 / 忙人 1.14；0 条在 23:00–06:00；高冷秒回每天正好 2 条（上限 2）；`deferred_reply` 仍不占上限（高冷正常好友单日到 4）✅ |
| 33 | 语义判定接口（`semantics.js`，和 `directive` 同构；尚未接大模型）：结构体只有 `{ "cause": "原因id" }`（14 个原因 + `none`，认中文别名），**大模型不准返回任何数字**，数字全由引擎算（基准表 × 同原因连发递减 × 持续聊天递减 × 人设旋钮）；`POST /user` 带 `semantics`、`POST /semantics` 后补、`GET /semantics` 说明书；被卡住（上课/睡觉）时挂到待看消息上，看到时和基础评价一起生效 | 19:00 醒着、豆包外向：中性「在吗」不受影响；`{cause:'insult', intensity:0.9}` / `{acts,sentiment}` / `{cause,affect}` / 多余字段 / 未知原因 / 两个不同原因 → 全部 400 且情绪不动（0.58 不变）；只给 `{cause:'insult'}` → 开心 0.58→0.33、委屈 +0.21、小脾气 +0.19、皮质醇 +0.11、压力 +0.14（负面 ×0.90 人设系数）；连发第 2 次 `"辱骂"` 力度 ×0.769（开心 −0.19）、第 3 次 ×0.625（−0.16）；换 `praise` 归 1（×0.645 持续聊天 ×1.12 外向 → 开心 +0.09）；`POST /semantics` 后补 tease 立刻生效、`none` 中性返回 applied:false。10:07 上课发 insult → queued，补 threat 覆盖 → 11:52 下课 `deferred_message_seen` 生效（委屈 +0.31、开心 −0.27、压力 +0.25、安全感 −0.20）；01:07 睡着发 affection → 补 care 覆盖 → 06:41 醒来生效（安全感 +0.13、催产素 +0.13、开心 +0.09）。不带 semantics 行为与之前一致，无报错 ✅ |
| 34 | 「一直夸 / 一直骂 / 又夸又骂」实测（`abuse-test.js`，豆包外向，19:00 起）：先暴露两个漏洞——① 骂人时基础奖励（催产素/多巴胺/安全感↑、委屈×0.30）盖过负面，连骂 20 句安全感反涨到 0.97、催产素 1.08；② 同原因连发计数只看「连续」不按时间重置，隔 3 小时再骂仍 ×0.526。修正：`semantics.js` 给每个原因加 `kind`（neg/pos/neutral）+ `tone()`，`emotion.js` 加 `tone:'neg'` 分支（不奖励、不消委屈），`RULES.repeatResetMin=30`，`daemon.js` 记 `lastSemanticAtMin` 超 30 分钟归 1 | 一直夸 ×20：v 0.58→0.71(#1)→0.80→0.87→0.95(#5)→1.0(#10 封顶)，多巴胺/催产素 ~1.12 封顶，安全感 1.0，压力 0.22→0，血清素 0.55→0.92 缓涨，后段每句 +0.019（麻木地板 ×0.3×聊天 ×0.48）｜一直骂 ×20：v 0.58→0.33→0.13→0(#3 起)，委屈 0→0.25→0.52(#3)→0.69(#5)→1.0(#15)，小脾气 0→0.22→0.62→1.0，安全感 0.62→0→(15 句后归 0)，催产素 0.45→0.07，皮质醇 0.25→0.65，血清素 0.55→0.24，压力 0.22→0.74，心情「低落→委屈」｜又夸又骂（夸骂交替 ×20）：v 一路被拉到 0（#10 起），委屈/小脾气 ~0.17/0.22 残留，皮质醇 0.25→1.01，安全感 0.82、血清素 0.51，心情 低落（忽冷忽热哄不回来）｜骂 5 再夸 5：骂完 v=0、委屈 0.69；夸回 5 句 v 只到 0.26、委屈/小脾气归 0，但心情仍低落｜夸 5→骂 1→夸 1：v 0.95→0.78，一句骂抵掉好几句夸｜隔 15 分/31 分骂：×0.769/×0.625（半小时内算连发），隔 3 小时再骂 ×1 归位 ✅ |
| 35 | 睡眠扰动（`sleep.js`）：90 分钟周期 + REM 做梦 + 噩梦惊醒（必醒）+ 自发微醒 + 夜醒失眠 + 半小时后重新犯困 + 半夜纠结发 `night_wake` + 早 `sleep_report`/`sleepDebt`；新活动 `night_awake`（`canReply=true`）；`nightReach` 人设旋钮 | 30 天快进（冬 12-14 起，`--scale=2400 --tickms=10`）：外向 噩梦 10 / 夜醒 14 晚 / 纠结 9 → 发出 `night_wake` 2（03:26、01:55）+ 忍住 6 / 失眠 5 / 重新睡着 16；平均夜睡 7.5h、质量 0.90、欠睡 21 分；`lifecheck` 29 完整天 0 硬伤。高冷（`--profile=deepseek`）：噩梦 10、夜醒 14 晚，纠结/半夜消息 0；夜睡 7.5h、质量 0.91；`lifecheck` 30 天 0 硬伤。HTTP 实测（×600，12-22 22:30 起，外向）：22:50 入睡 `canReply=false` → 22:51 发消息被卡 `queued` → 03:08 噩梦（severity 0.576「教室空无一人，灯一盏一盏灭掉」）→ `night_awake` `canReply=true`、`sleeping=false`、mood「半夜醒着·睡不着」→ `deferred_message_seen` + `proactive·deferred_reply` → 用户发消息 `canReply=true`、`wake.replied=true`、犯困缩到 8 分 → 03:16 `back_to_sleep` → 再发消息又被卡；无消息路径：03:12 `deliberation` → 03:26 `proactive·night_wake`（03:08 惊醒、犹豫 14 分钟，`meta.night.deliberationMin=14`）→ 03:27 `awaitingReply=true`；高冷同夜 03:08 噩梦 → 无任何 `proactive/deliberation/held_back` → 03:54 `back_to_sleep` ✅ |
| 36 | 疾病层 v1 · 感冒（`illness.js`）：受寒暴露 + 免疫 + 每晚判定 → 次日醒着发病；3–5 天病程（onset→peak→recovering→recovered）；7 症状 + 发烧（退烧药压、夜里高）；在家吃感冒药/退烧药；`fit` 小症状（每天 ≤6）；`body.inner.sick/fever` 接进 `physio-core`；`rest_sick` 新活动 + `planner` 病中排除运动/温泉/网吧/社团/咖啡馆/超市/打电话/散步；情绪发病/病中/康复；`care/affection` 触发 `comfort`；`share_state · sick`（7 小时冷却、概率 ×0.6）；`/status` `health` + `snapshot.health`；修了 4+1 个问题（`since` 空、退烧药导致 37.8↔37.1 反复播报→6h 滞回、半夜病好→白天才 `recovered`、`fit` 一天 12 次→6 次、`illness` 事件 `id` 覆盖 `evt-NNNN`→改 `coldId`） | 冬 30 天（豆包外向，12-14 起）：2 次感冒（12-24 06:40→12-27 06:40 实际 3 天，药 9 次，被烧 4 起 4 落，`fit` 18 次；01-12 06:40 第二次，间隔 19 天）；`rest_sick` 21 次；`lifecheck` 29 完整天 0 硬伤；`night_wake` 2（03:26 病中、01:55）。HTTP（12-23 起 ×2400）：06:40 发病 → 上课 `canReply=false`、`mood 发烧难受`、`tempC 37.8` → 11:51 `{cause:'care'}`：`comfort` 生效、`health.comforted=1`、安全感 0.38→0.74、催产素 0.50→0.98 → 12-27 06:40 `recovered`（3 天、药 8 次、被关心 1 次）。回归：`sem-test2`、`abuse-test`、`sleep-http-test2`（A/B/C）全部通过 ✅ |
| 37 | 说话任务书 `brief`（`mind/brief.js`，`mind.say.v1`）：每条 `proactive` 事件新增定性 `brief`（`at/who/where/trigger/self/situation/topic/replyContext/night/style`，不含任何身体数值）；`GET /events?view=brief` 只返任务书、`?view=proactive` 只筛主动事件；给大模型喂 `brief` 而不是 `state/meta` | 单测 6 种触发（longing / share_state sick·novel·weather / deferred_reply / night_wake）文本通顺、`deferred_reply` 带 `replyContext{userText,sentAt,whileDoing}`、`night_wake` 带 `night{scene,cause}`、`sick` 的 `topic.points` 只给定性症状；6 天快进 5 条 `proactive`（4 longing + 1 unanswered_followup）均带 `brief`；HTTP 实测 `GET /events?view=brief` → `{ok, view:"brief", schema:"mind.say.v1", briefs:[2]}`、`view=proactive` 带 `brief` 且仍带 `state`；`node --check` 通过 ✅ |
| 38 | 人物连贯性 v1（`journal.js` + `recall.js`，方案 A）：`emit()` 每事件喂 `journal.record`，按天写 `out/journal/YYYY-MM-DD.json`（`timeline` 00:00–24:00 分钟精度无缺口、跨午夜睡眠 `carried+since`、`overlays`、`events` 人话摘要、`meta.wake/night`）；`POST /recall {"query":{...}}` 六种 `ask`（`status_at/timeline/did/happened/sleep/latest`），模型只填枚举 + 时间坐标 `clock/date` 字符串，**数字/多余字段/未知枚举/非法时间一律 400**，引擎换算日期/查日志/返回事实卡 `mind.recall.v1`；`GET /recall` 说明书、`GET /journal?date=` 原始日志；`--reset` 清空日志 | 快进 3 天 7 小时（12-14 周一 00:00 → 12-17 07:00，`--scale=2400 --tickms=10`）：4 个日文件、每天 timeline 连续无缺口/重叠（20/20/18/4 段），12-17 含 `sleeping(00:00–02:21 carried since 22:50) → night_awake(02:21–02:36) → sleeping(02:36–06:40) → breakfast(06:40–开着)`，与 events.jsonl 逐条对得上；修了「迟到的 00:00 睡眠锚点把已有夜间段往回改」的问题；HTTP 端到端 18 条合法查询全部通过：`status_at today 06:00` →「我在家睡觉（前一晚 22:50 睡的，06:40 醒）。这期间：02:21 半夜迷迷糊糊醒了一下」、`02:25` 半夜醒着、`yesterday 15:00` 下午上课、`timeline` 全天 18 段、`did class/net` 有/`did today class` 没有（yes:false）、`happened proactive/night_awake` 有、`nightmare` 没有、`sleep last_night` 22:50→06:40 睡着 7h35m 夜醒 1 次 15 分、`sleep 12-14` partial、`latest` 07:00 在家吃早饭、未来日期 `missing:future`、今天未来时刻 `future_time`、日志前日期 `no_log`（note 写明日志从 2026-12-14 开始）；12 条非法查询（缺 ask/未知 ask/clock 数字/clock 格式/多余字段/未知 activity/未知 event/非法日期/date 缺 day/sleep today/from>to/缺 day）全部 400；`GET /recall`、`GET /journal` 200/404 正常 ✅ |

**主动消息频率实测（每种口径各 7 天：12-14 ~ 12-20）**

| 口径（模拟用户怎么回） | 7 天条数 | 日均 | 每日条数 | 最多/天 | 原因分布 | 时间分布 |
|---|---|---|---|---|---|---|
| 彻底冷落（从不回、从不主动） | 5 | 0.71 | 2,0,1,1,1,0,0 | 2 | longing 3、unanswered_followup 1、share_state 1（内容分享：小说） | 07 时×2、11 时、12 时×2；第 1 天思念→追问一次，之后被折扣压稀，第 2、6、7 天 **0 条**，最长 2.0 天不发 |
| 秒回（每条主动都回，自己不主动） | 27 | 3.86 | 4,3,4,4,4,4,4 | 4 | longing 21、share_state 4（含动漫 1）、bored 2 | 06–22 点；每天基本到每日上限 4（第 2 天 3 条是概率波动） |
| 正常好友（回 80% 主动；每天自己找你 2–3 次） | 28 | 4.00 | 4,5,4,4,3,4,4 | 5 | longing 9、deferred_reply 9、bored 5、unanswered_followup 3、share_state 2（含小说 1） | 06–22 点；白天上课时发来的消息攒到下课后补回 |
| 忙人（只回 40%，只在午休/晚上回，每天主动 0–1 次） | 11 | 1.57 | 3,2,1,2,1,1,1 | 3 | longing 5、unanswered_followup 3、deferred_reply 2、bored 1 | 被无视后折扣压低相关冲动，几天 1–2 条 |
| 黏人话痨（逢发必回；白天每 45–75 分主动找你，每次连发 5–8 条） | 34 | 4.86 | 5,5,5,6,6,3,4 | 6 | deferred_reply 28、longing 4、share_state 2（内容分享：小说） | 06–21 点；超上限的部分全来自 `deferred_reply` 不占每日限额 |

结论：冷落 0.7 条/天（7 天里 3 天一条没有）、忙人 1.6、秒回 3.9、正常好友 4.0、话痨 4.9（其中 4 条/天是补回，其他类型只剩 1 条/天）；没有 23:00–06:00 的消息；相邻两条最短 90 分钟（都发生在 `deferred_reply` 补回时不守 100 分钟冷却）、最长 2.0 天（冷落期被折扣压稀）。

---

## 已知限制

- 台词已完全解耦：系统不生成任何说话内容，只给 `motive + urgency + state`。
- 画面没有做：小世界目前是数据（`world.js`）+ `activity` 事件，`state.world` 告诉调用方“现在在哪、在干什么、到几点”。以后做 2D 地图可直接拿 `PLACES` 的坐标/物品和 `activity` 事件驱动角色移动、展示。
- 日程不再是固定时间表：只有「睡觉 + 工作日上学/通勤」是硬锚点，其余全由 `planner.js` 按状态/天气/季节/今天做过什么/随机现场决定，所以每天不一样。自己不会「中途改主意」（一个自由块内哪怕突然很饿，也是等这一块结束再决定；期间由 selfCare 兜底吃喝）；**现在唯一能中途插入的只有外部指令（`POST /directive`）**，而且只能打断可打断的活动，锚点/不可回复的活动会悬挂。硬锚点（上课/睡觉）不能被翘掉。
- 指令系统只做「即时指令」（立刻去吃饭/睡觉……）以及一个默认 1~6 分钟的随机 delay；不支持「三小时后去上课」这类长延迟预约、不支持取消/改口、delayMin 还没按距离+交通方式算——都记在根目录 TODO.md。
- 评分权重是手调的第一版，数值表在 `planner.js` 的 `CANDIDATES`，改一个数就改行为。
- 情绪变化的**基础部分**只看「谁说了话、等了多久、连聊第几条」，本身**不做语义分析**；语气影响（被骂委屈、被夸开心）靠 `semantics.js` 的结构体——接口和规则已就绪，但**还没接大模型**，不传 `semantics` 时仍是「被骂也会加开心」的旧行为（见 TODO）。现有规则也是手调的第一版基准表，同一句话夸十遍的效果靠持续聊天递减压着，不会厌烦也不会免疫。
- 被冷落之后无聊/思念/分享不再被完全封死，而是按 `1/(1+unanswered)³` 打折、仍可能偶尔冒一句；没有每日保底，冷落期可以连续几天一条不发（`forced` 已移除）。
- 事件叠加目前是「一个主事件块配一个副事件、从主事件开头并行开始」，不会在一个块里中途换副事件（比如上课先看小说再刷不了手机就发呆）；副事件不折减主事件收益（上课看动漫照样拿全份知识）；知识是 0~1 的单一数值，不分科目、不会遗忘。
- **记忆与连贯性 v1 只管「日志里发生过什么」**：`journal` 只记主活动/副事件/人话小事件，不存身体数值和情绪快照，所以答不了「早上 6 点你心情怎么样 / 饿不饿」；`events` 里的小事件是模板摘要（没有长描述、没有用户消息全文，`userText` 只留 60 字）；只能查日志覆盖的日期（`--reset` 后清零），没有跨天摘要、没有「上次去网吧是什么时候」这种检索、没有对话记忆（聊过什么/答应过什么）；`recall` 的 `answer` 是引擎模板句（略生硬，facts 才是准的）；同一时刻只服务一个角色（日志目录不按 profile 分）。`GET /recall` 的分类器（用户问题 → query 结构体 → 调 `POST /recall` → 事实 + 原问题给对话模型）还没接大模型，目前要手动 / 脚本发 query，见 TODO。
- **事件扰动目前只做了「睡觉」**：做梦/噩梦/夜醒/失眠/半夜纠结都在 `sleep.js`；上课、吃饭、游戏、自习等其他活动的扰动还没做。夜醒时 `night_awake` 的 `world.activity.until` 展示为早晨起床时刻（续睡后会切回 `sleeping`，但状态里看 `night_awake.until` 不准）。噩梦率在长期无人回复的冷落态（委屈 ~0.8）仍约 30%/夜，属刻意保留的「越孤单越容易做噩梦」，嫌多可调 `sleep.js` 的委屈系数。
- **疾病层目前只有「感冒」一种、第一版**：只影响自己，不传染给另一个角色；病中仍然要上课（硬锚点不可跳，只把自由时段换成 `rest_sick`），没有「请假/翘课/去医院」；不会因为生病改变 `canReply`（只由主活动决定）；`fever_up` 可能在清晨还睡着时发一条（如 06:29，冬 06:40 才醒），暂未按睡醒过滤；病后只做 12 天间隔，不区分毒株/季节累积；「被关心」只认 `care` / `affection` 两个语义原因，骂人不会加重病情。没有手工触发的 HTTP 接口（靠每晚判定 + 日期复现：冬 12-23 00:00 起步 → 12-24 06:40 发病；2027-01-11 起步 → 01-12 06:40 发病）。只实测了冬天 30 天（2 次）；夏天应更少但没单独跑过。

---

## 时间流逝与生活规律检查

- **默认 1:1 真实时间**：1 秒 tick 一次，每 tick 推进 1/60 心智分钟，所以现实 1 分钟 = 心智 1 分钟。
- **加速**：`--scale=N` → 1 现实秒 = N 心智秒（每 tick 推进 N/60 分钟）。`--scale=300`：1 秒 = 5 分钟，约 4.8 分钟跑完一天；`--scale=1200`：1 秒 = 20 分钟，72 秒一天（tick 粒度 20 分钟，时间只会落在整 20 分钟档）。`GET /status` 的 `timeflow` 会写当前 `mode: realtime | accelerated`、`scale`、`simMinPerTick`。
- **高频仿真（多口径主动消息测试用）**：`--tickms=毫秒` 改真实 tick 间隔（默认 1000，最小 5）。例：`--scale=9000 --tickms=25` → 每 tick 推进 3.75 心智分钟、秒速 150 心智分钟（一天 9.6 秒），同时保留 HTTP 口，可以外挂一个「模拟用户」脚本按仿真时钟发消息（见实测记录 26）。
- **不等速快进（回归用）**：`--ff=分钟数` 不开 HTTP、不等待，同步连跑 `分钟数 / 每 tick 分钟` 次 tick 后退出，事件照常写入 `out/events.jsonl`。例：
  ```powershell
  node mind\daemon.js --scale=300 --ff=11520 --clock=00:00 --date=2026-12-14 --reset   # 快进 8 天（5 分钟/tick，约 2 秒）
  node mind\lifecheck.js                                                                # 检查这 7 个完整天
  ```
- **`lifecheck.js` 查什么**：按天算 起床 / 入睡 / 夜间睡眠时长 / 白天清醒时长、早中晚三餐时间 + 自理吃零食次数 + 最长没吃东西的间隔、有没有 00:00–05:30 还在活动（夜里 `night_awake` 醒着不算违规）、有没有上课不在白天；规则：夜睡 <5h 或 >11h、清醒 >19h、入睡早于 20:00 或晚于 02:00、起得早于 05:00、一天 <2 顿正经饭、吃东西间隔 >7h → ❌（退出码 1）；起得晚于 09:30、少吃一顿 → ⚠️。

**实测结论（`--scale=300 --ff=11520`，四个季节各从周一起跑 8 天，共 28 个完整天）**：全部 0 硬伤。

| 季节 | 起床 | 入睡 | 夜睡 | 三餐（示例） | 最长挨饿 | 结果 |
|---|---|---|---|---|---|---|
| 冬 2026-12-14 起 7 天 | 06:40 | 22:50 | 7.8h | 早 06:40 / 午 11:50–12:00 / 晚 17:00–17:45 | 3.4–5.9h | ✅ 7/7 |
| 夏 2026-07-13 起 7 天 | 06:00 | 23:20 | 6.7h | 早 06:00 / 午 11:10–11:50 / 晚 17:15–18:20 | 3.8–6.5h | ✅ 7/7 |
| 春 2026-03-16 起 7 天 | 06:30 | 23:00 | 7.5h | 早 06:30 / 午 11:25–11:50 / 晚 17:10–18:15 | 3.4–6.4h | ✅ 7/7 |
| 秋 2026-10-12 起 7 天 | 06:30 | 23:10 | 7.3h | 早 06:30 / 午 11:05–11:50 / 晚 17:15–18:25 | 4.2–5.8h | ✅ 7/7 |

顺带修过的问题：
- 原来季节偏移让夏天变成「24:00 睡、05:40 起」只有 5.7h、春天 6.5h，现在四个季节都在 6.7–7.8h。
- 原来快撞上下一个锚点时（比如 13:35 距 13:40 通勤只剩 5 分钟）planner 还会选「操场锻炼」并被截成 5 分钟；现在 `chooseNext` 会跳过「最少时长都放不下」的候选，只剩短空档时兜底回家歇着。
- 天气是**一天一种**，没有“下午转雨”这种日内变化；也没有下雨忘带伞之类的细节（雨天的代价目前只体现在活动替换和心情上）。
- 时间是真实时间 1:1（`--scale` 只用于调试）；作息随季节变（夏 05:40–24:00 / 冬 06:30–23:00），周末起床时间与工作日相同。
- 被连续无视更多次后 `unanswered` 计数会继续累加（只用于展示，上限已固定 1 条/天）。
