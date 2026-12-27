'use strict';

/**
 * brief.js —— 主动消息的「说话任务书」标准（schema: mind.say.v1）
 *
 * 解决的问题：
 *   proactive 事件里的 state / meta 是给程序看的机器状态（几十个小数、激素、窗口）；
 *   直接丢给大模型，等于让它每次自己从仪表盘里提炼人话，还容易在回复里报数值（「我孤独值 0.6」）。
 *
 * 做法：
 *   引擎在发出 proactive 事件时，顺手用本模块把它翻译成一张定性的、短的「说话任务书」`event.brief`：
 *   - 全中文定性描述（「有点饿」「刚感冒第 2 天，有点低烧」「刚看完一段小说」），**不带任何身体数值**；
 *   - 字段固定、带 schema 版本号，调用方/提示词只认这一套；
 *   - 只讲三件事：此刻的处境（at/who/where）、为什么想说（trigger）、说的时候要带上的话题/语境
 *     （topic / replyContext / night）以及「怎么说话」的边界（style）；
 *   - 台词本身、发不发、怎么措辞仍由调用方决定。
 *
 * 输入（daemon.emitProactive 传入）：
 *   { eventId, reason, shareKey, night, pendingReply, urgency, snap, motiveText }
 * 输出：见 build() 末尾注释里的结构（也是 README「说话任务书」章节的标准）。
 *
 * 注意：大模型返回数字的禁令只针对「模型 → 引擎」方向（semantics / directive）；
 *   brief 是「引擎 → 模型」的输入，但仍然只给定性文本，避免模型把数值抄进台词。
 */

const SCHEMA = 'mind.say.v1';

const clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v));

// ── 定性映射 ─────────────────────────────────────────────────────────────────
function periodOf(hour) {
  if (hour < 5) return '凌晨';
  if (hour < 8) return '清晨';
  if (hour < 11) return '上午';
  if (hour < 13) return '中午';
  if (hour < 17) return '下午';
  if (hour < 19) return '傍晚';
  if (hour < 22) return '晚上';
  return '深夜';
}

function urgeOf(u) {
  if (u == null) return 'normal';
  if (u < 0.45) return 'low';
  if (u < 0.7) return 'normal';
  return 'high';
}

// 人设 → 一句话说话风格（给调用方搭提示词用，不是硬指令）
const STYLE_BY_PRESET = {
  aloof: '高冷：话少、克制、不黏人，不轻易示弱或撒娇',
  introvert: '内向：慢热、说话留余地，不主动黏人',
  neutral: '中性：自然平和，像普通朋友',
  extrovert: '外向：主动、话多、情绪藏不住，想到什么说什么',
  clingy: '黏人：亲昵、爱撒娇、存在感强，容易想对方',
};

function describeBody(n) {
  const out = [];
  if (n.hunger >= 0.78) out.push('饿得厉害');
  else if (n.hunger >= 0.55) out.push('有点饿');
  else out.push('不饿');
  if (n.thirst >= 0.7) out.push('挺渴');
  else if (n.thirst >= 0.45) out.push('有点口渴');
  if (n.sleepiness >= 0.75) out.push('很困');
  else if (n.sleepiness >= 0.5) out.push('有点困');
  else out.push('不困');
  if (n.energy >= 0.65) out.push('精力不错');
  else if (n.energy >= 0.4) out.push('精力一般');
  else out.push('有点累');
  if (n.stress >= 0.68) out.push('压力挺大');
  else if (n.stress >= 0.42) out.push('有点紧绷');
  else out.push('还算放松');
  if (n.socialNeed >= 0.6) out.push('有点想找人陪');
  return out.join('、');
}

function describeFeelings(e) {
  const out = [];
  if (e.valence >= 0.82) out.push('心情很好');
  else if (e.valence >= 0.65) out.push('心情不错');
  else if (e.valence >= 0.45) out.push('心情平静');
  else if (e.valence >= 0.25) out.push('有点低落');
  else out.push('心情不太好');
  if (e.loneliness >= 0.6) out.push('挺孤单的');
  else if (e.loneliness >= 0.43) out.push('有点想念人');
  if (e.dejection >= 0.5) out.push('有点委屈');
  else if (e.dejection >= 0.25) out.push('有点失落');
  if (e.irritation >= 0.55) out.push('有点烦躁');
  else if (e.irritation >= 0.3) out.push('有点小情绪');
  if (e.boredom >= 0.55) out.push('挺无聊');
  else if (e.boredom >= 0.35) out.push('有点无聊');
  if (e.security < 0.4) out.push('心里有点不踏实');
  return out.join('、');
}

// 伤病状态：只给定性说法（不带体温/比例等数值）
function describeHealth(h) {
  if (!h) return '健康';
  if (!h.sick) return '健康';
  const sym = [];
  const s = h.symptoms || {};
  if (s.runnyNose >= 0.25) sym.push('流鼻涕');
  if (s.sneeze >= 0.25) sym.push('打喷嚏');
  if (s.cough >= 0.22) sym.push('咳嗽');
  if (s.soreThroat >= 0.25) sym.push('嗓子疼');
  if (s.headache >= 0.25) sym.push('头疼');
  if (s.fatigue >= 0.35) sym.push('没力气');
  if (s.appetiteLoss >= 0.3) sym.push('没胃口');
  let fever = '';
  if (h.fever && h.fever.on) fever = h.fever.tempC >= 38 ? '发烧' : '有点低烧';
  const phase = h.phaseName || '刚发作';
  const dayTxt = h.day >= 3 ? '好几天了' : h.day === 2 ? '第 2 天' : '刚发作';
  const what = [fever, ...sym].filter(Boolean).slice(0, 4).join('、');
  return `感冒（${dayTxt}，${phase}）${what ? '：' + what : ''}`;
}

function weatherPhrase(w) {
  if (!w) return '';
  const name = w.name || w.id || '';
  const t = w.tempC;
  let feel = '';
  if (t && typeof t.low === 'number' && typeof t.high === 'number') {
    const mid = (t.low + t.high) / 2;
    if (mid <= 2) feel = '，挺冷的';
    else if (mid <= 9) feel = '，有点冷';
    else if (mid >= 30) feel = '，挺热的';
    else if (mid >= 25) feel = '，有点热';
    else feel = '，温度舒服';
  }
  return `${name}${feel}`;
}

// ── 触发原因 → 人话 ──────────────────────────────────────────────────────────
const SHARE_LABELS = {
  sick: '感冒了，想说说难受',
  hungry: '饿了，想念叨一句',
  thirsty: '口渴了',
  stressed: '有点压力，想吐吐槽',
  sleepy: '困得不行',
  sad: '心里难受，想找人说说话',
  happy: '心情不错，想分享',
  relaxed: '很放松，想分享',
  weather: '天气值得说一嘴',
  novel: '刚看小说，看到有意思的，想聊聊',
  anime: '刚看动漫，有段剧情想讲讲',
  tv: '刚看电视，有个片段想说说',
  music: '刚在听歌，有首曲子想分享',
};

const SHARE_WHY = {
  novel: '刚在看小说，碰到一段挺有意思的内容，有点想跟他聊聊',
  anime: '刚在看动漫，有段剧情挺想跟他讲讲',
  tv: '刚在看电视，有个片段挺想跟他说说',
  music: '刚在听歌，有首曲子挺想分享给他',
};

const TOPIC_LABEL = {
  sick: '感冒了', hungry: '饿了', thirsty: '口渴了', stressed: '压力大', sleepy: '困了',
  sad: '心里难受', happy: '心情不错', relaxed: '很放松', weather: '天气',
  novel: '看小说', anime: '看动漫', tv: '看电视', music: '听歌',
};

const SHARE_KIND = {
  weather: 'weather',
  novel: 'content', anime: 'content', tv: 'content', music: 'content',
};

function triggerOf(reason, opts) {
  const { snap, shareKey, night, pendingReply, health } = opts;
  switch (reason) {
    case 'longing':
      return { reason, label: '想他了', why: '已经有一阵子没和对方说上话了，心里空落落的，想找他聊两句' };
    case 'bored':
      return { reason, label: '无聊了', why: '手头的事有点没意思，坐不太住，想找人说说话' };
    case 'unanswered_followup':
      return { reason, label: '没等到回复', why: '之前发出去的消息一直没等到回复，有点放不下，想再轻轻问一句' };
    case 'share_state': {
      const label = SHARE_LABELS[shareKey] || '想分享一下此刻的状态';
      let why;
      if (shareKey === 'sick') why = `正感冒难受${health && health.fever && health.fever.on ? '，还有点烧' : ''}，人昏昏沉沉的，想跟对方说一声`;
      else if (shareKey === 'hungry' || shareKey === 'thirsty' || shareKey === 'sleepy') why = `此刻${label.replace(/，.*/, '')}，没多想就想到他了`;
      else if (shareKey === 'weather') why = `外面${weatherPhrase(snap.weather)}，想顺嘴跟他提一句`;
      else if (SHARE_WHY[shareKey]) why = SHARE_WHY[shareKey];
      else why = label;
      return { reason, label, why };
    }
    case 'deferred_reply': {
      const at = pendingReply && pendingReply.at ? pendingReply.at : '';
      const act = pendingReply && pendingReply.actName ? pendingReply.actName : '忙别的事';
      const why = at
        ? `之前在忙（${act}），没顾上回对方 ${at} 发来的消息，现在空下来了，心里惦记着，想补上`
        : `之前没顾上回对方的消息，现在空下来了，想补上`;
      return { reason, label: '补回之前没回的消息', why };
    }
    case 'night_wake': {
      const n = night || {};
      let why;
      if (n.cause === 'nightmare') {
        why = `半夜被噩梦惊醒，心里发慌、缓不过来${n.scene ? `（梦见${n.scene}）` : ''}，怕吵到对方又忍不住想找他`;
      } else if (n.cause === 'insomnia') {
        why = '半夜翻来覆去睡不着，有点不安，忍不住想找他';
      } else {
        why = '半夜醒着，心里空落落的，犹豫了一阵还是想找他';
      }
      return { reason, label: '半夜没忍住', why };
    }
    default:
      return { reason, label: '想说话', why: '此刻就是想找人说句话' };
  }
}

// ── 话题 / 语境 ──────────────────────────────────────────────────────────────
function topicOf(shareKey, snap, health) {
  if (!shareKey) return null;
  const kind = SHARE_KIND[shareKey] || (shareKey === 'weather' ? 'weather' : 'body');
  const label = TOPIC_LABEL[shareKey] || (SHARE_LABELS[shareKey] || shareKey).replace(/，.*/, '');
  const points = [];
  if (kind === 'content') {
    const what = { novel: '小说', anime: '动漫', tv: '电视', music: '歌' }[shareKey] || '刚看的东西';
    const drive = snap.shareDrive || 0;
    points.push(`刚在${shareKey === 'music' ? '听' : '看'}${what}，碰到一段挺有意思的内容，想跟对方聊聊${drive >= 0.7 ? '（憋了一会儿，挺想说的）' : ''}`);
  } else if (shareKey === 'weather') {
    points.push(`外面${weatherPhrase(snap.weather)}`);
  } else if (shareKey === 'sick' && health && health.sick) {
    points.push(describeHealth(health));
    points.push('人有点昏沉，想跟对方说一声自己不舒服');
  } else {
    // 生理/情绪类分享：给一句对应的定性状态
    const e = snap.emotion || {};
    switch (shareKey) {
      case 'hungry': points.push('肚子有点饿了'); break;
      case 'thirsty': points.push('有点口渴'); break;
      case 'sleepy': points.push('困得睁不开眼'); break;
      case 'stressed': points.push('压力有点大，心里绷着'); break;
      case 'sad': points.push('心里有点难受，想找人说说话'); break;
      case 'happy': points.push('心情不错，遇到点开心的事'); break;
      case 'relaxed': points.push('整个人很放松，舒服得想分享'); break;
      default: points.push(describeFeelings(e));
    }
  }
  return { key: shareKey, kind, label, points: points.filter(Boolean) };
}

function replyContextOf(pendingReply) {
  if (!pendingReply) return null;
  return {
    userText: pendingReply.text || '',
    sentAt: pendingReply.at || null,
    whileDoing: pendingReply.actName || null,
    note: '这条消息当时被卡住了没回，现在可以补回',
  };
}

function nightOf(night) {
  if (!night) return null;
  const causeLabel = { nightmare: '噩梦惊醒', insomnia: '失眠', wake: '半夜醒来' }[night.cause] || '半夜醒来';
  return {
    cause: causeLabel,
    scene: night.scene || null,
    hesitated: '一阵',
    note: '深夜，对方大概率在睡觉，消息要轻一点、别吵人',
  };
}

function leadOf(who, where) {
  // 「豆包在家吃早饭」而不是「豆包在家在家吃早饭」：活动名已带「在…」就直接用
  if (!where.place) return `${who.name}${where.doing}`;
  if (where.doing.startsWith('在')) return `${who.name}${where.doing}`;
  const tail = where.doing.startsWith(where.place) ? where.doing : where.place + where.doing;
  return `${who.name}在${tail}`;
}

function situationOf(p) {
  const { at, who, where, trigger, self } = p;
  const also = where.also ? `，顺便${where.also}` : '';
  const healthShort = self.health === '健康' ? '' : '，身体不太舒服：' + self.health.replace(/：.*/, '');
  const feel = `${self.feelings}${healthShort}`;
  return `${at.period}，${leadOf(who, where)}${also}；人${feel}；${trigger.why}。`;
}

// ── 入口 ─────────────────────────────────────────────────────────────────────
/**
 * @param {Object} input
 *   { eventId, reason, shareKey, night, pendingReply, urgency, snap }
 *   snap = currentSnapshot() 的返回值（只读取，用于翻译成定性文本；不会原样放进 brief）
 * @returns {Object} mind.say.v1 说话任务书
 */
function build(input) {
  const snap = input.snap || {};
  const reason = input.reason || 'longing';
  const health = snap.health || null;
  const profile = snap.profile || {};
  const persona = snap.persona || {};
  const date = snap.date || {};
  const clock = snap.clock || '';
  const hour = typeof snap.hour === 'number' ? snap.hour : (parseInt(clock.split(':')[0], 10) || 0);

  const at = {
    clock,
    period: periodOf(hour),
    date: date.dateKey || null,
    weekday: date.weekdayName || null,
    dayType: snap.world && snap.world.dayType === 'weekend' ? '周末' : '工作日',
    season: (date.season && date.season.name) || date.seasonName || null,
    weather: weatherPhrase(snap.weather),
  };

  const who = {
    name: profile.name || profile.displayName || persona.name || 'TA',
    gender: profile.genderLabel || '',
    temperament: persona.preset ? (persona.name || persona.preset) : '',
    style: STYLE_BY_PRESET[persona.preset] || '',
  };

  const world = snap.world || {};
  const where = {
    place: (world.place && world.place.name) || '',
    doing: (world.activity && world.activity.name) || '发呆',
    also: (world.overlay && world.overlay.active && world.overlay.name) || null,
  };

  const n = snap.needs || {};
  const e = snap.emotion || {};
  const self = {
    mood: snap.mood || '',
    body: describeBody(n),
    feelings: describeFeelings(e) || '心情还算平静',
    health: describeHealth(health),
  };

  const trigger = Object.assign(
    triggerOf(reason, { snap, shareKey: input.shareKey, night: input.night, pendingReply: input.pendingReply, health }),
    { urge: urgeOf(input.urgency) },
  );

  const brief = {
    schema: SCHEMA,
    eventId: input.eventId || null,
    at,
    who,
    where,
    trigger,
    self,
    situation: '',
    topic: topicOf(input.shareKey, snap, health),
    replyContext: replyContextOf(input.pendingReply),
    night: nightOf(input.night),
    style: {
      voice: '像随手发的一条消息，口语、自然、有活人味',
      length: '短，一两句就够',
      avoid: ['报数值或身体指标（如「孤独值 0.6」）', '提到系统、引擎、规则这类词', '像在汇报身体状况'],
    },
  };
  brief.situation = situationOf(brief);
  return brief;
}

module.exports = { SCHEMA, build };