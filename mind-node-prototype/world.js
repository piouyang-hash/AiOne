'use strict';

/**
 * world.js —— 小世界：事物集合（地点 + 设施） + 事件集合（活动 + 日程） + 效果
 *
 * 这个文件不依赖 daemon，纯数据 + 纯函数，以后要接 2D 地图、做画面，直接拿这里的数据用。
 *
 * 地点 PLACES：家、学校、食堂、操场、图书馆、网吧、温泉、路上（各带「物品/设施」清单和地图坐标）
 * 活动 ACTIVITIES：一天里会发生的“事件”，每个活动声明：
 *     place         发生在哪个地点
 *     canReply      执行过程中收到用户消息能不能回复（false = 特殊状态：调用方看 replyBlock.code）
 *     canProactive  执行过程中能不能主动发消息（false = 不会产生 proactive 事件）
 *     canSelfCare   能不能中途自己吃/喝/泡温泉（默认 true；上课/自习/睡觉这类不行）
 *     enter         进入时对身体的刺激（applyEnter 处理）
 *     perHour       玩的时候每小时对身体/情绪的持续增量
 *     note          给人看的说明
 * 日程不在这里：固定时间表已取消，只剩「睡觉 + 工作日上学」两个硬锚点，其余活动由 planner.js 现场决定。
 * 叠加的副事件（一边吃饭一边刷手机 / 上课看小说…）在 overlays.js 与 daemon 的 enterActivity 里处理。
 *
 * 每个活动都带「收益」：
 *     gain      人看的收益说明（会写进 activity 事件）
 *     enter     进入时的一次性收益/效果（applyEnter 处理）
 *     perHour   执行中每小时的持续收益/效果（applyPerHour 处理；知识 knowledge 也在 inner 里）
 * 副事件（overlays.js）另有一套 perHour，与主事件并行、同时生效（收益相加）。
 *
 * 日历与天气（calendar.js）：
 *     - 星期决定工作日 / 周末；季节决定作息界限（夏天起得早、冬天起得晚）和天气分布
 *     - 天气会影响：户外活动被替换成室内替代（badWeatherAlt）、自由时段可选清单、心情/激素
 *       （applyWeather），并由 daemon 发一条 weather 事件
 */

const calendar = require('./calendar');

const DOW = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
const DAY_MIN = 1440;
const clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v));
const clamp13 = (v) => clamp(v, 0, 1.3);

// ── 地点 / 事物集合 ─────────────────────────────────────────────────────────
const PLACES = {
  home:       { id: 'home',       name: '家',     kind: 'home',   x: 20, y: 82, things: ['床', '书桌', '台灯', '冰箱', '锅', '洗衣机'] },
  school:     { id: 'school',     name: '学校',   kind: 'school', x: 15, y: 15, things: ['课桌', '黑板', '讲台', '粉笔', '书包'] },
  canteen:    { id: 'canteen',    name: '食堂',   kind: 'food',   x: 38, y: 18, things: ['打饭窗口', '餐盘', '汤桶', '长桌', '筷子'] },
  playground: { id: 'playground', name: '操场',   kind: 'sport',  x: 55, y: 45, things: ['跑道', '篮球架', '单杠', '看台'] },
  library:    { id: 'library',    name: '图书馆', kind: 'study',  x: 20, y: 45, things: ['书架', '阅览桌', '台灯', '借书机'] },
  netcafe:    { id: 'netcafe',    name: '网吧',   kind: 'fun',    x: 82, y: 78, things: ['电脑', '耳机', '沙发', '泡面', '快乐水'] },
  hotspring:  { id: 'hotspring',  name: '温泉',   kind: 'rest',   x: 88, y: 22, things: ['温泉池', '毛巾', '躺椅', '淋浴'] },
  road:       { id: 'road',       name: '路上',   kind: 'transit',x: 50, y: 92, things: ['行道树', '小卖部', '共享单车', '红绿灯'] },
  supermarket:{ id: 'supermarket',name: '超市',   kind: 'shop',   x: 62, y: 66, things: ['货架', '购物车', '收银台', '冰柜', '生鲜区'] },
  club:       { id: 'club',       name: '社团活动室', kind: 'social', x: 40, y: 30, things: ['长桌', '白板', '投影仪', '音箱', '沙发'] },
  cafe:       { id: 'cafe',       name: '咖啡馆', kind: 'fun',    x: 72, y: 52, things: ['吧台', '卡座', '咖啡机', '蛋糕柜', '落地窗'] },
};

// ── 活动 / 事件集合 ─────────────────────────────────────────────────────────
const ACTIVITIES = {
  // 睡觉：不能回消息、不能主动发、不能自理
  sleeping:      { name: '在家睡觉',     place: 'home',       canReply: false, canProactive: false, canSelfCare: false, enter: ['sleep'],
                   gain: '精力回满、睡眠压力清空、压力往下掉',
                   note: '睡觉期间收到消息不回复、也不主动发消息' },
  // 半夜被扰动（噩梦/微醒/失眠）后醒着：算醒着（能回消息、也能主动发，但只走「半夜睡不着纠结要不要发消息」那一条路），但还困
  night_awake:   { name: '半夜醒着',     place: 'home',       canReply: true,  canProactive: true,  canSelfCare: false,
                   gain: '睡不着很困（由 sleep.js 的夜醒流程接管：缓神/翻身/看手机/纠结要不要发消息，缓过来再睡回去）',
                   note: '半夜醒着：算醒着能回消息，但只允许「补回消息」或「半夜忍不住想找他」两种主动消息；不会去吃饭/泡温泉' },
  breakfast:     { name: '在家吃早饭',   place: 'home',       canReply: true,  canProactive: true,  enter: ['eat'],
                   gain: '饱腹 +0.8、血糖 +0.16、多巴胺 +0.10、压力 −0.08' },
  commute_am:    { name: '去学校路上',   place: 'road',       canReply: true,  canProactive: true,
                   gain: '换地点（家 → 学校）' },
  class_am:      { name: '上午上课',     place: 'school',     canReply: false, canProactive: false, canSelfCare: false, enter: ['class'],
                   perHour: { knowledge: 0.008, stress: 0.03, dopamine: -0.02 },
                   gain: '知识 +0.008/小时、压力 +0.03/小时', note: '上课中：不能回消息、不会主动发' },
  lunch:         { name: '食堂吃午饭',   place: 'canteen',    canReply: true,  canProactive: true,  enter: ['eat', 'water'],
                   gain: '饱腹 +0.8、血糖 +0.16、多巴胺 +0.10、压力 −0.08、水分 +' },
  nap:           { name: '回家午休',     place: 'home',       canReply: false, canProactive: false, canSelfCare: false, enter: ['nap'],
                   gain: '精力 +0.15、睡眠压力 −0.15、压力 −0.08',
                   note: '午休中：不能回消息、不会主动发' },
  commute_pm:    { name: '去学校路上',   place: 'road',       canReply: true,  canProactive: true,
                   gain: '换地点（家 → 学校）' },
  class_pm:      { name: '下午上课',     place: 'school',     canReply: false, canProactive: false, canSelfCare: false, enter: ['class'],
                   perHour: { knowledge: 0.008, stress: 0.03, dopamine: -0.02 },
                   gain: '知识 +0.008/小时、压力 +0.03/小时', note: '上课中：不能回消息、不会主动发' },
  exercise:      { name: '操场锻炼',     place: 'playground', canReply: false, canProactive: false, canSelfCare: false, enter: ['exercise'],
                   outdoor: true, badWeatherAlt: 'study',
                   perHour: { endorphin: 0.04 },
                   gain: '内啡肽 +0.18、多巴胺 +0.10、压力 −0.12、精力 −0.08，之后每小时内啡肽 +0.04',
                   note: '锻炼中（手机放包里）：不能回消息、不会主动发' },
  dinner:        { name: '食堂吃晚饭',   place: 'canteen',    canReply: true,  canProactive: true,  enter: ['eat', 'water'],
                   gain: '饱腹 +0.8、血糖 +0.16、多巴胺 +0.10、压力 −0.08、水分 +' },
  study:         { name: '图书馆自习',   place: 'library',    canReply: false, canProactive: false, canSelfCare: false, enter: ['study'],
                   perHour: { knowledge: 0.006, stress: 0.015, serotonin: 0.02 },
                   gain: '知识 +0.006/小时、血清素 +0.02/小时、压力 +0.015/小时',
                   note: '自习中（手机静音）：不能回消息、不会主动发' },
  gaming:        { name: '网吧打游戏',   place: 'netcafe',    canReply: false, canProactive: false, canSelfCare: false, enter: ['gaming'],
                   perHour: { dopamine: 0.30, endorphin: 0.10, stress: -0.12, energy: -0.04 },
                   gain: '多巴胺 +0.30/小时、内啡肽 +0.10/小时、压力 −0.12/小时、精力 −0.04/小时',
                   note: '开黑中：不能回消息、不会主动发' },
  internet:      { name: '网吧上网',     place: 'netcafe',    canReply: true,  canProactive: true,  enter: ['gamingLight'],
                   perHour: { dopamine: 0.12, stress: -0.06 },
                   gain: '多巴胺 +0.12/小时、压力 −0.06/小时' },
  homework:      { name: '在家写作业',   place: 'home',       canReply: false, canProactive: false, canSelfCare: false,
                   perHour: { knowledge: 0.007, stress: 0.02 },
                   gain: '知识 +0.007/小时、压力 +0.02/小时', note: '写作业中：不能回消息、不会主动发' },
  relax:         { name: '在家自由时间', place: 'home',       canReply: true,  canProactive: true,
                   perHour: { dopamine: 0.03, stress: -0.03 },
                   gain: '多巴胺 +0.03/小时、压力 −0.03/小时' },
  // 生病（感冒）时才会被选到：在家裹着被子躺着养病（不是睡着，能回消息、能主动说难受）
  rest_sick:     { name: '在家养病',     place: 'home',       canReply: true,  canProactive: true,
                   perHour: { stress: -0.03 },
                   gain: '躺着养病：恢复加快一点、压力 −0.03/小时',
                   note: '感冒了，在家裹着被子躺着' },
  walk:          { name: '操场散步',     place: 'playground', canReply: true,  canProactive: true,  enter: ['walk'],
                   outdoor: true, badWeatherAlt: 'relax',
                   perHour: { endorphin: 0.03, stress: -0.04 },
                   gain: '内啡肽 +0.06、之后每小时内啡肽 +0.03、压力 −0.04/小时' },
  hotspring:     { name: '泡温泉',       place: 'hotspring',  canReply: true,  canProactive: true,  enter: ['hotspring'],
                   outdoor: true, badWeatherAlt: 'relax',
                   gain: '内啡肽 +0.35、皮质醇 −0.30、压力 −0.35、催产素 +0.20、多巴胺 +0.10' },
  commute_night: { name: '回家路上',     place: 'road',       canReply: true,  canProactive: true,
                   gain: '换地点（学校/外面 → 家）' },
  // ── 生活 / 社交类活动（让一天不只有 睡-吃-上课-自习-网吧-瘫着）──────────────
  cook:          { name: '在家做饭',     place: 'home',       canReply: true,  canProactive: true,  enter: ['cook'],
                   gain: '饱腹 +0.88、血糖 +0.17、多巴胺 +0.14、压力 −0.10、催产素 +0.04' },
  laundry:       { name: '在家洗衣服',   place: 'home',       canReply: true,  canProactive: true,  enter: ['laundry'],
                   perHour: { stress: -0.02 },
                   gain: '压力 −0.04、血清素 +0.02、多巴胺 +0.02/小时（换洗衣服清爽了）' },
  grocery:       { name: '超市买东西',   place: 'supermarket',canReply: true,  canProactive: true,  enter: ['shop'],
                   perHour: { stress: -0.02 },
                   gain: '多巴胺 +0.08、压力 −0.05；顺手买了点零食' },
  club:          { name: '社团活动',     place: 'club',       canReply: false, canProactive: false, canSelfCare: false, enter: ['club'],
                   perHour: { oxytocin: 0.06, dopamine: 0.03 },
                   gain: '社交 +0.35、催产素 +0.18、多巴胺 +0.10、压力 −0.10，之后每小时催产素 +0.06',
                   note: '社团活动中：大家在一间屋里，不太方便一直看手机，不能回消息、不会主动发' },
  call:          { name: '给朋友打电话', place: 'home',       canReply: false, canProactive: false, enter: ['call'],
                   perHour: { oxytocin: 0.05, stress: -0.03 },
                   gain: '社交 +0.30、催产素 +0.15、压力 −0.10、多巴胺 +0.04',
                   note: '打电话中：手机占着，不能回消息、不会主动发' },
  hangout:       { name: '和朋友去咖啡馆', place: 'cafe',     canReply: true,  canProactive: true,  enter: ['hangout'],
                   perHour: { dopamine: 0.05, stress: -0.04, oxytocin: 0.04 },
                   gain: '社交 +0.40、催产素 +0.20、多巴胺 +0.14、压力 −0.12，之后每小时多巴胺 +0.05' },
};

for (const [id, a] of Object.entries(ACTIVITIES)) a.id = id;

// ── 日程不在这里 ─────────────────────────────────────────────────────────────
// 固定日程已取消：只剩「睡觉 + 工作日上学」两个硬锚点，其余活动由 planner.js 按状态/天气/季节/随机现场决定。

// ── 天气对活动的影响 ─────────────────────────────────────────────────────────
/** 这个活动在今天的天气下是否不能照常进行（户外 + 天气 bad；下雪泡温泉除外） */
function badWeatherFor(act, weather) {
  if (!act || !act.outdoor || !weather) return false;
  if (weather.outdoor !== 'bad') return false;
  if (weather.id === 'snow' && act.id === 'hotspring') return false;
  return true;
}

/** 天气不好时换成什么（默认回家呆着） */
function weatherAlt(actId, weather) {
  const a = ACTIVITIES[actId];
  return (a && a.badWeatherAlt) || 'relax';
}

/** 天气切换时对身体的刺激（血清素 / 多巴胺 / 压力 / 皮质醇） */
function applyWeather(body, w) {
  if (!body || !w) return '';
  const S = body.secretions, N = body.inner;
  switch (w.id) {
    case 'sunny':
      S.serotonin = clamp13(S.serotonin + 0.06); S.dopamine = clamp13(S.dopamine + 0.04);
      return '☀️ 大晴天：血清素和多巴胺都涨了一点，心情跟着亮起来';
    case 'cloudy':
      S.serotonin = clamp13(S.serotonin + 0.02);
      return '⛅ 多云：不冷不热，还算舒服';
    case 'overcast':
      S.serotonin = clamp(S.serotonin - 0.03, 0, 1.3); N.stress = clamp(N.stress + 0.02);
      return '☁️ 天阴下来了：情绪被压了一点';
    case 'rain':
      S.serotonin = clamp(S.serotonin - 0.04, 0, 1.3); N.stress = clamp(N.stress + 0.03);
      return '🌧️ 下小雨了：有点闷，不太想出门';
    case 'storm':
      S.serotonin = clamp(S.serotonin - 0.05, 0, 1.3); N.stress = clamp(N.stress + 0.06); S.cortisol = clamp13(S.cortisol + 0.05);
      return '⛈️ 打雷下大雨：心里有点发紧，今天别在外面待';
    case 'snow':
      S.endorphin = clamp13(S.endorphin + 0.03); S.dopamine = clamp13(S.dopamine + 0.03); N.stress = clamp(N.stress + 0.02);
      return '🌨️ 下雪了：冷，但有点想拍张照';
    case 'fog':
      S.serotonin = clamp(S.serotonin - 0.02, 0, 1.3);
      return '🌫️ 起雾了：能见度不高，走路慢一点';
    default:
      return '';
  }
}

// ── 进入活动时的身体刺激（不依赖 physio-core，直接改 body）────────────────────
function applyEnter(body, eff) {
  const S = body.secretions, N = body.inner, O = body.organs;
  switch (eff) {
    case 'sleep':
      if (!body.sleeping) { body.sleeping = true; return '😴 躺下睡觉'; }
      return '';
    case 'wake':
      if (body.sleeping) { body.sleeping = false; return '⏰ 起床'; }
      return '';
    case 'eat':
      O.stomach.fullness = clamp(O.stomach.fullness + 0.80);
      O.blood.glucose = clamp(O.blood.glucose + 0.16, 0, 1.2);
      S.insulin = clamp13(S.insulin + 0.28);
      S.ghrelin = clamp(S.ghrelin - 0.45);
      S.dopamine = clamp13(S.dopamine + 0.10);
      S.saliva = clamp(S.saliva + 0.12, 0, 1.2);
      N.stress = clamp(N.stress - 0.08);
      return '🍚 吃饭：胃被填满，血糖上来';
    case 'water':
      O.blood.hydration = clamp(O.blood.hydration + 0.42);
      S.saliva = clamp(S.saliva + 0.22, 0, 1.2);
      return '💧 顺手喝了杯水';
    case 'nap':
      N.energy = clamp(N.energy + 0.15);
      N.sleepPressure = clamp(N.sleepPressure - 0.15);
      N.stress = clamp(N.stress - 0.08);
      return '😌 午休一会儿，精神回来一点';
    case 'exercise':
      S.adrenaline = clamp13(S.adrenaline + 0.15);
      S.endorphin = clamp13(S.endorphin + 0.18);
      S.dopamine = clamp13(S.dopamine + 0.10);
      N.stress = clamp(N.stress - 0.12);
      N.energy = clamp(N.energy - 0.08);
      S.sweat = clamp(S.sweat + 0.25, 0, 1.2);
      return '🏃 开始锻炼：内啡肽和肾上腺素一起上来，出了点汗';
    case 'class':
      return '📖 上课铃响，坐好';
    case 'study':
      N.stress = clamp(N.stress + 0.04);
      return '📚 摊开书开始自习';
    case 'gaming':
      S.dopamine = clamp13(S.dopamine + 0.10);
      N.stress = clamp(N.stress - 0.06);
      return '🎮 坐下开黑，耳机一戴';
    case 'gamingLight':
      S.dopamine = clamp13(S.dopamine + 0.06);
      return '💻 找了台机子坐下';
    case 'walk':
      S.endorphin = clamp13(S.endorphin + 0.06);
      return '🚶 沿着跑道慢慢走两圈';
    case 'hotspring':
      S.endorphin = clamp13(S.endorphin + 0.35);
      S.cortisol = clamp(S.cortisol - 0.30, 0, 1.3);
      N.stress = clamp(N.stress - 0.35);
      S.oxytocin = clamp13(S.oxytocin + 0.20);
      S.sweat = clamp(S.sweat + 0.45, 0, 1.2);
      S.dopamine = clamp13(S.dopamine + 0.10);
      return '♨️ 泡进温泉里';
    case 'cook':
      O.stomach.fullness = clamp(O.stomach.fullness + 0.88);
      O.blood.glucose = clamp(O.blood.glucose + 0.17, 0, 1.2);
      S.insulin = clamp13(S.insulin + 0.30);
      S.ghrelin = clamp(S.ghrelin - 0.45);
      S.dopamine = clamp13(S.dopamine + 0.14);
      S.saliva = clamp(S.saliva + 0.14, 0, 1.2);
      S.oxytocin = clamp13(S.oxytocin + 0.04);
      N.stress = clamp(N.stress - 0.10);
      return '🍳 自己下厨：油烟、香味，出锅比食堂吃得舒服';
    case 'laundry':
      N.stress = clamp(N.stress - 0.04);
      S.serotonin = clamp13(S.serotonin + 0.02);
      S.dopamine = clamp13(S.dopamine + 0.02);
      return '🧺 把脏衣服丢进洗衣机';
    case 'shop':
      S.dopamine = clamp13(S.dopamine + 0.08);
      N.stress = clamp(N.stress - 0.05);
      return '🛒 推着购物车在超市转';
    case 'club':
      N.social = clamp(N.social + 0.35);
      S.oxytocin = clamp13(S.oxytocin + 0.18);
      S.dopamine = clamp13(S.dopamine + 0.10);
      N.stress = clamp(N.stress - 0.10);
      N.energy = clamp(N.energy - 0.03);
      return '🤝 社团活动室热闹起来，大家凑一桌';
    case 'call':
      N.social = clamp(N.social + 0.30);
      S.oxytocin = clamp13(S.oxytocin + 0.15);
      N.stress = clamp(N.stress - 0.10);
      S.dopamine = clamp13(S.dopamine + 0.04);
      return '📞 拨通了朋友的电话，聊起来';
    case 'hangout':
      N.social = clamp(N.social + 0.40);
      S.oxytocin = clamp13(S.oxytocin + 0.20);
      S.dopamine = clamp13(S.dopamine + 0.14);
      N.stress = clamp(N.stress - 0.12);
      N.energy = clamp(N.energy - 0.05);
      return '☕ 和朋友在咖啡馆坐下，聊得很开心';
    default:
      return '';
  }
}

// ── 活动执行过程中的每小时持续影响 ───────────────────────────────────────────
function applyPerHour(body, act, dtMin) {
  if (!act || !act.perHour) return;
  const S = body.secretions, N = body.inner;
  const h = dtMin / 60;
  for (const [k, v] of Object.entries(act.perHour)) {
    if (k in S) S[k] = clamp(S[k] + v * h, 0, 1.3);
    else if (k in N) N[k] = clamp(N[k] + v * h, 0, 1);
  }
}

function placeOf(actId) {
  const a = ACTIVITIES[actId];
  return a ? PLACES[a.place] : null;
}

module.exports = {
  DOW, DAY_MIN, PLACES, ACTIVITIES,
  applyEnter, applyPerHour, placeOf,
  badWeatherFor, weatherAlt, applyWeather,
};