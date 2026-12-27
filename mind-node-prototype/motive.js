'use strict';

/**
 * motive.js —— 动机描述
 *
 * 系统只负责回答两件事：
 *   1. 现在想不想说话、有多想（urgency 0..1）
 *   2. 为什么想说话（motive：一句给人看的说明 + reason 枚举）
 * 「具体说什么」不归这里管 —— 由调用方拿着 motive + state 自己去生成。
 *
 * describe(reason, ctx) → { motive: string, urgency: number }
 */

const clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v));
const illness = require('./illness');

function fmtMin(min) {
  const m = Math.max(0, Math.round(min));
  if (m < 60) return `${m} 分钟`;
  const h = Math.floor(m / 60), mm = m % 60;
  return mm ? `${h} 小时 ${mm} 分钟` : `${h} 小时`;
}

/**
 * @param {string} reason 'bored' | 'longing' | 'share_state' | 'unanswered_followup' | 'deferred_reply' | 'morning_reply'
 * @param {Object} ctx    { snap, sinceUserMin, sinceOutMin, unanswered, shareKey, pendingWakeAt, lonelinessTrigger, boredom, activityName, activityMin }
 */
function describe(reason, ctx) {
  const snap = ctx.snap;
  const e = snap.emotion || {};
  const needs = snap.needs || {};
  const hor = snap.hormones || {};

  switch (reason) {
    case 'bored':
      return {
        motive: `有点无聊：正在${ctx.activityName || '发呆'}（已经 ${fmtMin(ctx.activityMin || 0)}），手头这事没什么意思，`
          + `想找他随便说两句（无聊值 ${ctx.boredom != null ? ctx.boredom : '?'}）`,
        urgency: clamp(0.30 + (Number(ctx.boredom) || 0.5) * 0.5, 0.3, 0.9),
      };

    case 'longing':
      return {
        motive: `想找他说话：已经 ${fmtMin(ctx.sinceUserMin)} 没有互动，孤独值 ${e.loneliness} 超过阈值 ${ctx.lonelinessTrigger}`
          + `（安全感 ${e.security} / 委屈 ${e.dejection}）`,
        urgency: clamp(e.loneliness),
      };

    case 'share_state': {
      const key = ctx.shareKey || 'any';
      const detail = {
        hungry:   [`饥饿 ${Math.round(needs.hunger * 100)}%（饥饿素 ${hor.ghrelin}）`, needs.hunger],
        sleepy:   [`困意 ${Math.round(needs.sleepiness * 100)}%（褪黑素 ${hor.melatonin}）`, needs.sleepiness],
        happy:    [`心情很好（效价 ${e.valence}，多巴胺 ${hor.dopamine}）`, e.valence],
        sad:      [`在哭（泪 ${hor.tears}，委屈 ${e.dejection}）`, 0.8],
        relaxed:  [`很放松（内啡肽 ${hor.endorphin}）`, 0.6],
        thirsty:  [`口渴 ${Math.round(needs.thirst * 100)}%（唾液 ${hor.saliva}）`, needs.thirst],
        stressed: [`压力 ${Math.round(needs.stress * 100)}%（皮质醇 ${hor.cortisol}）`, needs.stress],
        weather:  [(() => {
          const w = snap.weather || {};
          const t = w.tempC ? ` ${w.tempC.low}~${w.tempC.high}℃` : '';
          return `外面${(w.icon || '') + (w.name || '天气变了')}${t}（${w.note || ''}）`;
        })(), 0.5],
        // 内容分享：小事件（看小说 / 看动漫 / 看电视）攒出来的分享欲
        novel:    [`刚在看小说，看到一段有意思的内容（分享欲 ${Math.round((ctx.shareDrive || 0) * 100)}%），想跟他聊聊`, 0.42 + 0.35 * (ctx.shareDrive || 0)],
        anime:    [`刚在看动漫，有段剧情挺想讲的（分享欲 ${Math.round((ctx.shareDrive || 0) * 100)}%），想跟他聊聊`, 0.40 + 0.35 * (ctx.shareDrive || 0)],
        tv:       [`刚在看电视，看到一个不错的节目（分享欲 ${Math.round((ctx.shareDrive || 0) * 100)}%），想跟他聊聊`, 0.38 + 0.35 * (ctx.shareDrive || 0)],
        music:    [`刚在听歌，有首歌特别想分享给他（分享欲 ${Math.round((ctx.shareDrive || 0) * 100)}%）`, 0.36 + 0.35 * (ctx.shareDrive || 0)],
        // 感冒了：生病中（illness.js 设置的 'sick' 分享）
        sick:     [(() => {
          const h = snap.health || {};
          const sym = illness.symptomSummary(h);
          const ph = { onset: '刚发作', peak: '最难受的时候', recovering: '在好转' }[h.phase] || '';
          return `感冒了（${sym || '不太舒服'}，病程第 ${h.day || 1} 天${ph ? '，' + ph : ''}），人昏昏沉沉的，想跟他说说难受`;
        })(), 0.42 + 0.40 * ((snap.health && snap.health.severity) || 0.5)],
        any:      [`心情 ${snap.mood}`, 0.5],
      }[key] || ['状态有变化', 0.5];
      return {
        motive: `想把此刻的状态分享出去：${detail[0]}`,
        urgency: clamp(Number(detail[1]) || 0.5),
        // 来源标注：body = 生理/情绪/天气状态；content = 小事件（看小说/动漫/电视）攒出的分享欲
        source: ['novel', 'anime', 'tv', 'music'].includes(key) ? 'content' : 'body',
        shareKey: key,
      };
    }

    case 'unanswered_followup':
      return {
        motive: `上一条主动消息发出 ${fmtMin(ctx.sinceOutMin)} 没有回复（累计第 ${ctx.unanswered} 次未回），`
          + `委屈 ${e.dejection} / 小脾气 ${e.irritation}，但还是想再温和地试探一次`,
        urgency: 0.4,
      };

    case 'deferred_reply':
    case 'morning_reply': {
      // 之前在「不能回复」的活动（睡觉/上课/自习/开黑/锻炼/午休/写作业）里收到的消息，
      // 活动结束后才看到——现在想回他
      const p = ctx.pendingReply || {};
      const where = p.actName ? `正在${p.actName}` : '在忙';
      return {
        motive: `之前 ${p.at || ctx.pendingWakeAt || ''} 用户来过消息，当时${where}，没法回；现在结束了，想回他`,
        urgency: 0.85,
      };
    }

    case 'night_wake': {
      // 半夜被噩梦吓醒 / 失眠翻来覆去：纠结了半天要不要发消息，最后没忍住（sleep.js 的 deliberation → send）
      const n = ctx.night || {};
      const what = n.cause === 'nightmare'
        ? `做噩梦惊醒了${n.scene ? '（「' + n.scene + '」）' : ''}，心里发慌、缓不过来`
        : n.cause === 'longing' ? '半夜醒了，翻来覆去睡不着，突然特别想他'
        : '半夜醒着，心里有说不清的情绪，特别想找他说句话';
      return {
        motive: `${what}；看了一眼时间（${n.clock || ctx.hourStr || ''}），犹豫了 ${fmtMin(n.deliberationMin || 0)}，怕吵醒他，最后还是没忍住想发条消息`,
        urgency: Math.round((0.45 + 0.5 * (n.severity != null ? n.severity : 0.5)) * 100) / 100,
      };
    }

    default:
      return { motive: '默认动机', urgency: 0.5 };
  }
}

module.exports = { describe, fmtMin };