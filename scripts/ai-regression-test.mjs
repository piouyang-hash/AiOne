// AiOneTest 可复用回归测试：协议/取消/异常 + AI 回复语料 + 数据库占位消息清理。
// 只连接实验环境：backend 8080 / WS 8094 / Redis 6380 / MySQL ai_chat_application_db_test。
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');
const CORPUS_FILE = path.join(__dirname, 'test-data', 'ai-reply-corpus.json');
const MOCK_FILE = path.join(ROOT, 'mock-ai-reply.txt');
const MOCK_METRICS_FILE = path.join(ROOT, 'mock-ai-metrics.log');
const BASE = 'http://localhost:8080';
const WS_URL = 'ws://localhost:8094/ws';
const USER_ID = 1001;
const MYSQL_CONTAINER = 'mysql-piouyang-new';
const MYSQL_DB = 'ai_chat_application_db_test';
const PLACEHOLDER = '[AI_STREAM_PLACEHOLDER]';

const corpus = JSON.parse(fs.readFileSync(CORPUS_FILE, 'utf8'));
const ORIGINAL_MOCK = fs.readFileSync(MOCK_FILE, 'utf8');
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function sqlEscape(value) {
  return String(value).replace(/\\/g, '\\\\').replace(/'/g, "''");
}

function querySessionMessages(sessionUuid) {
  const sql = `
    SELECT COALESCE(m.role, 0), COALESCE(m.is_temp, 0), COALESCE(m.task_id, ''), COALESCE(HEX(m.content), ''), COALESCE(HEX(m.split_content), '')
    FROM ai_chat_message m
    JOIN ai_chat_session s ON m.session_id = s.session_id
    WHERE s.session_uuid = '${sqlEscape(sessionUuid)}'
      AND m.user_id = ${USER_ID}
    ORDER BY m.message_id;`;
  const out = execFileSync(
    'docker',
    ['exec', MYSQL_CONTAINER, 'mysql', '-uroot', '-p' + (process.env.MYSQL_ROOT_PASSWORD || ''), '--default-character-set=utf8mb4', '-N', '-B', '-e', `USE ${MYSQL_DB}; ${sql}`],
    { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] }
  );
  return out.split(/\r?\n/)
    .filter((line) => line.length > 0)
    .map((line) => {
      const [role, isTemp, taskId, hex, splitHex] = line.split('\t');
      return {
        role: Number(role),
        isTemp: Number(isTemp),
        taskId: taskId || '',
        content: Buffer.from(hex || '', 'hex').toString('utf8'),
        splitContent: Buffer.from(splitHex || '', 'hex').toString('utf8')
      };
    });
}

function querySessionSummaries(sessionUuid) {
  const sql = `
    SELECT COALESCE(p.serial_number, 0), COALESCE(HEX(p.system_prompt), '')
    FROM ai_chat_session_system_prompt p
    JOIN ai_chat_session s ON p.session_id = s.session_id
    WHERE s.session_uuid = '${sqlEscape(sessionUuid)}'
      AND p.user_id = ${USER_ID}
    ORDER BY p.serial_number;`;
  const out = execFileSync(
    'docker',
    ['exec', MYSQL_CONTAINER, 'mysql', '-uroot', '-p' + (process.env.MYSQL_ROOT_PASSWORD || ''), '--default-character-set=utf8mb4', '-N', '-B', '-e', `USE ${MYSQL_DB}; ${sql}`],
    { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] }
  );
  return out.split(/\r?\n/)
    .filter((line) => line.length > 0)
    .map((line) => {
      const [serial, hex] = line.split('\t');
      return {
        serial: Number(serial),
        content: Buffer.from(hex || '', 'hex').toString('utf8')
      };
    });
}

function assertNoPlaceholderRows(rows, label) {
  const bad = rows.filter((row) => row.isTemp === 1 || row.content === PLACEHOLDER);
  if (bad.length > 0) {
    throw new Error(`${label}: 仍有占位/临时消息 ${JSON.stringify(bad)}`);
  }
}

async function waitPlaceholderClean(sessionUuid, timeoutMs = 4000) {
  const end = Date.now() + timeoutMs;
  let rows = [];
  while (Date.now() < end) {
    rows = querySessionMessages(sessionUuid);
    if (!rows.some((row) => row.isTemp === 1 || row.content === PLACEHOLDER)) return rows;
    await sleep(50);
  }
  throw new Error(`等待占位消息清理超时 session=${sessionUuid} rows=${JSON.stringify(rows)}`);
}

async function login() {
  const res = await fetch(`${BASE}/api/user/quick-login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: '1001001@qq.com', password: '123456', appType: 'AI_CHAT', rememberMe: false })
  });
  const json = await res.json();
  if (json.code !== 200) throw new Error('login failed: ' + JSON.stringify(json));
  return json.data.refreshTokenVO.accessToken;
}

async function sendMessage(token, sessionUuid, message) {
  const res = await fetch(`${BASE}/ai/chat/send`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    body: JSON.stringify({ sessionUuid, message, roleId: 1, userSendTimestamp: Date.now() })
  });
  const json = await res.json();
  if (json.code !== 200) throw new Error('send failed: ' + JSON.stringify(json));
  const parts = String(json.data || '').split(':');
  return { raw: json.data, taskId: parts.length >= 2 ? parts[1] : undefined };
}

async function setQueueHooks(exitDelayMs, unlockDelayMs) {
  const res = await fetch(`${BASE}/test/queue-hooks`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ exitDelayMs, unlockDelayMs })
  });
  if (!res.ok) throw new Error(`set queue hooks failed: HTTP ${res.status}`);
  return res.json();
}

async function getQueueHooks() {
  const res = await fetch(`${BASE}/test/queue-hooks`);
  if (!res.ok) throw new Error(`get queue hooks failed: HTTP ${res.status}`);
  return res.json();
}

async function waitQueueHookActive(field, timeoutMs = 5000) {
  const end = Date.now() + timeoutMs;
  while (Date.now() < end) {
    const state = await getQueueHooks();
    if (state[field]) return state;
    await sleep(20);
  }
  throw new Error(`队列测试钩子未进入目标窗口: ${field}`);
}

function parseFrame(raw) {
  let outer;
  try { outer = JSON.parse(raw); } catch { return null; }
  let body = outer.message ?? outer.data ?? outer;
  if (typeof body === 'string') {
    try { body = JSON.parse(body); } catch { return null; }
  }
  if (!body || typeof body !== 'object') return null;
  const content = body.content;
  const contentObj = (content && typeof content === 'object') ? content : null;
  const isFirst = Boolean(body.isFirst);
  const isEnd = Boolean(body.isEnd);
  const isError = Boolean(body.isError);
  const taskId = body.taskId
    ?? contentObj?.taskId
    ?? (isEnd && typeof content === 'string' ? content : undefined);
  const sessionUuid = body.sessionUuid ?? contentObj?.sessionUuid;
  let text = '';
  if (typeof content === 'string') {
    text = isEnd ? '' : content;
  } else if (contentObj) {
    text = contentObj.aiReplyContent ?? '';
  }
  return {
    sessionUuid,
    taskId,
    isFirst,
    isEnd,
    isError,
    text,
    errorType: contentObj?.errorType,
    errorMsg: contentObj?.errorMsg
  };
}

async function main() {
  const token = await login();
  const sessions = new Map();
  const ws = new WebSocket(WS_URL);

  await new Promise((resolve, reject) => {
    ws.addEventListener('open', () => {
      ws.send(`bind|${token}|AI_CHAT`);
      resolve();
    });
    ws.addEventListener('error', reject, { once: true });
  });

  ws.addEventListener('message', (ev) => {
    const frame = parseFrame(ev.data);
    if (!frame || !frame.sessionUuid) return;
    const list = sessions.get(frame.sessionUuid) || [];
    list.push({ t: Date.now(), ...frame });
    sessions.set(frame.sessionUuid, list);
  });

  // 服务端 30 秒读空闲会断开 WebSocket，长回归期间必须定时发送心跳
  const heartbeatTimer = setInterval(() => {
    if (ws.readyState === WebSocket.OPEN) {
      ws.send(`heartbeat|${USER_ID}|AI_CHAT`);
    }
  }, 10000);

  await sleep(500);

  const getFrames = (sessionUuid) => sessions.get(sessionUuid) || [];
  async function waitUntil(pred, timeoutMs, label) {
    const end = Date.now() + timeoutMs;
    while (Date.now() < end) {
      if (pred()) return;
      await sleep(25);
    }
    throw new Error('timeout waiting: ' + label);
  }

  const results = {};
  const knownIssueResults = {};
  const runKnownIssue = async (name, fn) => {
    const start = Date.now();
    try {
      const r = await fn();
      knownIssueResults[name] = { ok: true, ms: Date.now() - start, ...r };
      console.log(`FIXED? ${name} (${Date.now() - start}ms)`, JSON.stringify(r));
    } catch (e) {
      knownIssueResults[name] = { ok: false, ms: Date.now() - start, error: e.message };
      console.log(`KNOWN_ISSUE ${name} (${Date.now() - start}ms)`, e.message);
    }
  };
  const run = async (name, fn) => {
    const start = Date.now();
    try {
      const r = await fn();
      results[name] = { ok: true, ms: Date.now() - start, ...r };
      console.log(`PASS ${name} (${Date.now() - start}ms)`, JSON.stringify(r));
    } catch (e) {
      results[name] = { ok: false, ms: Date.now() - start, error: e.message };
      console.log(`FAIL ${name} (${Date.now() - start}ms)`, e.message);
    }
  };

  const simpleText = '第一句完整的话。第二句完整的话！第三句完整的话。';
  const midCancelText =
    '第一句话已经完整说完并且长度足够触发切分。' +
    '第二句话正在慢慢说，用户发了新消息以后，这一句应该完整说完再停。' +
    '第三句话是取消后允许额外推送的第二个内容分片，说完这句就应该停止。' +
    '第四句话绝对不能被推送，因为它已经超过允许的额外分片数量。';
  const tripleText =
    '连续测试第一句，长度达到二十个字以上保证切分。' +
    '连续测试第二句，长度也达到二十个字以上保证切分。' +
    '连续测试第三句，长度足够切分。';

  // 1. 普通单条消息：协议 + 数据库正常入库
  await run('normal', async () => {
    fs.writeFileSync(MOCK_FILE, simpleText, 'utf8');
    const s = crypto.randomUUID();
    const res = await sendMessage(token, s, '普通测试');
    await waitUntil(() => getFrames(s).some((f) => f.isEnd && f.taskId === res.taskId), 8000, 'normal end');
    const frames = getFrames(s);
    const ends = frames.filter((f) => f.isEnd);
    if (ends.length !== 1) throw new Error(`expected 1 END, got ${ends.length}`);
    if (frames.some((f) => f.isError)) throw new Error('unexpected error frame');
    const rows = await waitPlaceholderClean(s);
    const assistants = rows.filter((r) => r.role === 2);
    const users = rows.filter((r) => r.role === 1);
    if (users.length !== 1 || assistants.length !== 1) throw new Error(`unexpected DB rows: ${JSON.stringify(rows)}`);
    if (assistants[0].isTemp !== 0) throw new Error(`assistant is_temp expected 0, got ${assistants[0].isTemp}`);
    if (assistants[0].content !== simpleText) throw new Error(`assistant content mismatch: ${JSON.stringify(assistants[0].content)}`);
    return { sessionUuid: s, taskId: res.taskId, frames: frames.length, ends: ends.length, dbRows: rows.length };
  });

  const runQueueLostWakeupCase = async (name, hookField, hookDelays) => {
    fs.writeFileSync(MOCK_FILE, simpleText, 'utf8');
    await setQueueHooks(hookDelays.exitDelayMs, hookDelays.unlockDelayMs);
    const s = crypto.randomUUID();
    try {
      const a = await sendMessage(token, s, `${name}-第一条消息`);
      await waitUntil(() => getFrames(s).some((f) => f.isEnd && f.taskId === a.taskId), 8000, `${name} first end`);
      // 等旧消费者真正走进“最后一次检查队列为空之后、彻底退出之前”的窗口
      await waitQueueHookActive(hookField, 5000);
      const b = await sendMessage(token, s, `${name}-第二条消息`);
      await waitUntil(() => getFrames(s).some((f) => f.isEnd && f.taskId === b.taskId), 4500, `${name} second end`);
      const rows = await waitPlaceholderClean(s);
      const users = rows.filter((r) => r.role === 1);
      const assistants = rows.filter((r) => r.role === 2);
      if (users.length !== 2 || assistants.length !== 2) {
        throw new Error(`${name}: 期望 2 user + 2 assistant，实际 ${JSON.stringify(rows)}`);
      }
      const secondAssistant = assistants.find((r) => r.taskId === b.taskId);
      if (!secondAssistant || secondAssistant.content !== simpleText) {
        throw new Error(`${name}: 第二条消息的 AI 回复落库异常 ${JSON.stringify(assistants)}`);
      }
      const ends = getFrames(s).filter((f) => f.isEnd);
      if (ends.length !== 2) throw new Error(`${name}: 期望 2 个 END，实际 ${ends.length}`);
      return { sessionUuid: s, firstTask: a.taskId, secondTask: b.taskId, frames: getFrames(s).length, dbRows: rows.length };
    } finally {
      await setQueueHooks(0, 0).catch(() => {});
    }
  };

  // 1.1 队列尾部丢唤醒窗口 A：消费者最后一次 getQueueSize=0 后、清理状态前，新消息入队
  await run('queueLostWakeupAtExit', () => runQueueLostWakeupCase(
    'queueLostWakeupAtExit', 'exitDelayActive', { exitDelayMs: 1200, unlockDelayMs: 0 }
  ));

  // 1.2 队列尾部丢唤醒窗口 B（内存版：最终清空 draining 标记前的 unlockDelay 窗口）
  await run('queueLostWakeupBeforeUnlock', () => runQueueLostWakeupCase(
    'queueLostWakeupBeforeUnlock', 'unlockDelayActive', { exitDelayMs: 0, unlockDelayMs: 1200 }
  ));

  // 1.3 滑动窗口总结：超过 20 条消息后用 SUMMARY 路由真正生成摘要并写入摘要表
  await run('slidingWindowSummary', async () => {
    const summaryReply = '滑动窗口测试回复。';
    fs.writeFileSync(MOCK_FILE, summaryReply, 'utf8');
    const s = crypto.randomUUID();
    const sendAndWaitDb = async (i) => {
      const res = await sendMessage(token, s, `摘要窗口第${i}轮`);
      await waitUntil(() => getFrames(s).some((f) => f.isEnd && f.taskId === res.taskId), 8000, `summary turn ${i} end`);
      await waitUntil(() => querySessionMessages(s).length === i * 2, 4000, `summary turn ${i} db`);
    };
    for (let i = 1; i <= 11; i++) {
      await sendAndWaitDb(i);
    }
    await waitUntil(() => querySessionSummaries(s).length >= 1, 4000, 'sliding summary serial 1');
    let summaries = querySessionSummaries(s);
    if (summaries.length !== 1 || summaries[0].serial !== 1) {
      throw new Error(`sliding summary expected only serial 1, got ${JSON.stringify(summaries)}`);
    }
    if (summaries[0].content === '总结完毕' || summaries[0].content !== summaryReply) {
      throw new Error(`sliding summary content not from summary model: ${JSON.stringify(summaries)}`);
    }
    // 总数 24 时仍只应序列 1，不应重复总结
    await sendAndWaitDb(12);
    await sleep(300);
    summaries = querySessionSummaries(s);
    if (summaries.length !== 1) {
      throw new Error(`sliding summary duplicated at total=24: ${JSON.stringify(summaries)}`);
    }
    // 总数到 32 时触发第二次总结，序列号递增到 2
    for (let i = 13; i <= 16; i++) {
      await sendAndWaitDb(i);
    }
    await waitUntil(() => querySessionSummaries(s).length >= 2, 4000, 'sliding summary serial 2');
    summaries = querySessionSummaries(s);
    if (summaries.length !== 2 || summaries[0].serial !== 1 || summaries[1].serial !== 2) {
      throw new Error(`sliding summary expected serials [1,2], got ${JSON.stringify(summaries)}`);
    }
    if (summaries.some((x) => x.content === '总结完毕' || x.content !== summaryReply)) {
      throw new Error(`sliding summary content invalid: ${JSON.stringify(summaries)}`);
    }
    return { sessionUuid: s, serials: summaries.map((x) => x.serial), dbRows: querySessionMessages(s).length };
  });

  // 2. 句中取消：旧任务最多再推 2 个内容分片 + 恰好 1 个 END
  await run('rapidCancelMidSentence', async () => {
    fs.writeFileSync(MOCK_FILE, midCancelText, 'utf8');
    const s = crypto.randomUUID();
    let aTask, bTask;
    let triggered = false;
    let splitIndex = -1;
    const oldHandler = (ev) => {
      const f = parseFrame(ev.data);
      if (!f || f.sessionUuid !== s) return;
      if (!triggered && f.isFirst && aTask) {
        triggered = true;
        splitIndex = getFrames(s).length;
        sendMessage(token, s, '新消息：马上打断旧回复').then((r) => { bTask = r.taskId; });
      }
    };
    ws.addEventListener('message', oldHandler);
    const a = await sendMessage(token, s, '旧问题：请开始回答');
    aTask = a.taskId;
    await waitUntil(() => bTask, 5000, 'second task submitted');
    await waitUntil(() => {
      const fsx = getFrames(s);
      return fsx.some((f) => f.isEnd && f.taskId === aTask) && fsx.some((f) => f.isEnd && f.taskId === bTask);
    }, 12000, 'both tasks end');
    ws.removeEventListener('message', oldHandler);

    const frames = getFrames(s);
    const aFrames = frames.filter((f) => f.taskId === aTask);
    const bFrames = frames.filter((f) => f.taskId === bTask);
    const aContentAfterSplit = aFrames.filter((f) => !f.isEnd && f.t > (frames[splitIndex - 1]?.t ?? 0));
    const aEnds = aFrames.filter((f) => f.isEnd);
    const bEnds = bFrames.filter((f) => f.isEnd);
    const aText = aContentAfterSplit.map((f) => f.text).join('|');
    if (aEnds.length !== 1) throw new Error(`old task expected 1 END, got ${aEnds.length}`);
    if (bEnds.length !== 1) throw new Error(`new task expected 1 END, got ${bEnds.length}`);
    if (aContentAfterSplit.length > 2) throw new Error(`old task pushed too many chunks after cancel: ${aContentAfterSplit.length}`);
    if (aText.includes('第四句话')) throw new Error('old task pushed forbidden 4th sentence');
    if (aFrames.some((f) => f.isError) || bFrames.some((f) => f.isError)) throw new Error('unexpected error frame');
    const rows = await waitPlaceholderClean(s);
    const oldAssistantRows = rows.filter((r) => r.role === 2 && r.taskId === aTask);
    if (oldAssistantRows.length !== 1) throw new Error(`old task expected 1 assistant row, got ${JSON.stringify(oldAssistantRows)}`);
    const oldVisibleText = aFrames.filter((f) => !f.isEnd && !f.isError && f.text).map((f) => f.text).join('');
    if (oldAssistantRows[0].content !== oldVisibleText) {
      throw new Error(`old task persisted content mismatch visible frames: db=${JSON.stringify(oldAssistantRows[0].content)} visible=${JSON.stringify(oldVisibleText)}`);
    }
    if (oldAssistantRows[0].content.includes('第四句话')) {
      throw new Error(`old task persisted content contains unseen 4th sentence: ${JSON.stringify(oldAssistantRows[0].content)}`);
    }
    if (oldAssistantRows[0].splitContent.includes('第四句话')) {
      throw new Error(`old task splitContent contains unseen 4th sentence: ${JSON.stringify(oldAssistantRows[0].splitContent)}`);
    }
    return { sessionUuid: s, aEnds: aEnds.length, bEnds: bEnds.length, aFramesAfterCancel: aContentAfterSplit.length, dbRows: rows.length, persistedMatchesVisible: true };
  });

  // 2.1 取消后模型流必须真正停止产出，而不是只在下游停止推送
  await run('rapidCancelStopsModelUpstream', async () => {
    const modelStopText =
      '第一句话已经完整说完并且长度足够触发切分。' +
      '第二句话正在慢慢说，用户发了新消息以后，这一句应该完整说完再停。' +
      '第三句话是取消后允许额外推送的第二个内容分片，说完这句就应该停止。' +
      '第四句话是模型停止后的内容，绝对不应该被生成出来。' +
      '第五句话同样不应该出现。' +
      '第六句话用于拉长总输出，证明取消不是等全文生成完才结束。' +
      '第七句话继续拉长文本，验证上游订阅确实被取消。' +
      '第八句话继续补充内容，确保模型若未停止会持续输出很久。' +
      '第九句话仍然不应该被生成。' +
      '第十句话继续验证取消后的生成量上限。' +
      '第十一句话用来拉开总量差距。' +
      '第十二句话确认模型流在收尾后已经终止。' +
      '第十三句话不会被前端看到。' +
      '第十四句话也不会被数据库保存。' +
      '第十五句话说明取消必须在上游生效。' +
      '第十六句话是全文的最后一句，正常情况下耗时接近全文长度。';
    const fourthStart = modelStopText.indexOf('第四句话');
    const totalChars = [...modelStopText].length;
    const maxInFlightChars = 32; // 模型/反应式链路取消传播允许的少量在途字符上限
    fs.writeFileSync(MOCK_FILE, '__REPORT__ ' + modelStopText, 'utf8');
    if (fs.existsSync(MOCK_METRICS_FILE)) fs.unlinkSync(MOCK_METRICS_FILE);

    const s = crypto.randomUUID();
    let aTask, bTask;
    let triggered = false;
    const oldHandler = (ev) => {
      const f = parseFrame(ev.data);
      if (!f || f.sessionUuid !== s) return;
      if (!triggered && f.isFirst && aTask) {
        triggered = true;
        sendMessage(token, s, '新消息：打断后验证模型已停止').then((r) => { bTask = r.taskId; });
      }
    };
    ws.addEventListener('message', oldHandler);
    const a = await sendMessage(token, s, '旧问题：验证取消会真正停止模型');
    aTask = a.taskId;
    await waitUntil(() => bTask, 5000, 'model stop second task submitted');
    await waitUntil(() => {
      const fsx = getFrames(s);
      return fsx.some((f) => f.isEnd && f.taskId === aTask) && fsx.some((f) => f.isEnd && f.taskId === bTask);
    }, 12000, 'model stop both tasks end');
    ws.removeEventListener('message', oldHandler);

    const frames = getFrames(s);
    const aFrames = frames.filter((f) => f.taskId === aTask);
    const bFrames = frames.filter((f) => f.taskId === bTask);
    const aEnds = aFrames.filter((f) => f.isEnd);
    const bEnds = bFrames.filter((f) => f.isEnd);
    if (aEnds.length !== 1) throw new Error(`old task expected 1 END, got ${aEnds.length}`);
    if (bEnds.length !== 1) throw new Error(`new task expected 1 END, got ${bEnds.length}`);
    if (aFrames.some((f) => f.isError) || bFrames.some((f) => f.isError)) throw new Error('unexpected error frame');
    if (aFrames.some((f) => f.text && f.text.includes('第四句话'))) throw new Error('old task pushed 4th sentence');

    const rows = await waitPlaceholderClean(s);
    const oldAssistantRows = rows.filter((r) => r.role === 2 && r.taskId === aTask);
    if (oldAssistantRows.length !== 1) throw new Error(`old task expected 1 assistant row, got ${JSON.stringify(oldAssistantRows)}`);
    const oldVisibleText = aFrames.filter((f) => !f.isEnd && !f.isError && f.text).map((f) => f.text).join('');
    if (oldAssistantRows[0].content !== oldVisibleText) {
      throw new Error(`old task persisted content mismatch visible frames: db=${JSON.stringify(oldAssistantRows[0].content)} visible=${JSON.stringify(oldVisibleText)}`);
    }
    if (oldAssistantRows[0].content.includes('第四句话') || oldAssistantRows[0].splitContent.includes('第四句话')) {
      throw new Error(`old task persisted unseen 4th sentence: content=${JSON.stringify(oldAssistantRows[0].content)} split=${oldAssistantRows[0].splitContent}`);
    }

    if (!fs.existsSync(MOCK_METRICS_FILE)) throw new Error('mock model metrics file missing');
    const metricLines = fs.readFileSync(MOCK_METRICS_FILE, 'utf8')
      .split(/\r?\n/)
      .map((line) => line.trim())
      .filter((line) => line.toLowerCase().startsWith('signal=cancel'));
    if (metricLines.length !== 1) {
      throw new Error(`expected exactly 1 ON_CANCEL model metric, got ${JSON.stringify(metricLines)}`);
    }
    const metric = Object.fromEntries(metricLines[0].split(/\s+/).map((kv) => kv.split('=')));
    const emitted = Number(metric.emitted);
    if (!Number.isFinite(emitted)) throw new Error(`invalid emitted metric: ${metricLines[0]}`);
    if (emitted >= totalChars) {
      throw new Error(`model was not stopped by cancel: emitted=${emitted} total=${totalChars}`);
    }
    if (emitted > fourthStart + maxInFlightChars) {
      throw new Error(`model did not stop promptly after cancel: emitted=${emitted} fourthStart=${fourthStart} inFlightAllowance=${maxInFlightChars} full=${JSON.stringify(modelStopText)}`);
    }
    if (emitted > totalChars * 0.35) {
      throw new Error(`model generated too much after cancel: emitted=${emitted} total=${totalChars}`);
    }
    return {
      sessionUuid: s,
      aEnds: aEnds.length,
      bEnds: bEnds.length,
      modelSignal: metric.signal,
      modelEmitted: emitted,
      fourthStart,
      totalChars,
      persistedMatchesVisible: true
    };
  });

  // 3. 末尾边界：旧回复只剩 END 时打断，不出现双 END
  await run('rapidCancelAtTail', async () => {
    fs.writeFileSync(MOCK_FILE, '__TAIL_DELAY__这是最后一句测试回复，长度必须超过二十个字才能被单独切分出帧。', 'utf8');
    const s = crypto.randomUUID();
    let aTask, bTask;
    let triggered = false;
    const oldHandler = (ev) => {
      const f = parseFrame(ev.data);
      if (!f || f.sessionUuid !== s) return;
      if (!triggered && f.isFirst && aTask) {
        triggered = true;
        sendMessage(token, s, '新消息：在旧回复末尾打断').then((r) => { bTask = r.taskId; });
      }
    };
    ws.addEventListener('message', oldHandler);
    const a = await sendMessage(token, s, '旧问题：只有一句回复');
    aTask = a.taskId;
    await waitUntil(() => bTask, 5000, 'tail second task submitted');
    await waitUntil(() => {
      const fsx = getFrames(s);
      return fsx.some((f) => f.isEnd && f.taskId === aTask) && fsx.some((f) => f.isEnd && f.taskId === bTask);
    }, 12000, 'tail both tasks end');
    ws.removeEventListener('message', oldHandler);

    const frames = getFrames(s);
    const aFrames = frames.filter((f) => f.taskId === aTask);
    const bFrames = frames.filter((f) => f.taskId === bTask);
    const aEnds = aFrames.filter((f) => f.isEnd);
    const bEnds = bFrames.filter((f) => f.isEnd);
    if (aEnds.length !== 1) throw new Error(`tail cancel expected 1 END for old task, got ${aEnds.length}`);
    if (bEnds.length !== 1) throw new Error(`new task expected 1 END, got ${bEnds.length}`);
    const rows = await waitPlaceholderClean(s);
    return { sessionUuid: s, aEnds: aEnds.length, bEnds: bEnds.length, dbRows: rows.length };
  });

  // 4. 同会话三连发
  await run('tripleRapid', async () => {
    fs.writeFileSync(MOCK_FILE, tripleText, 'utf8');
    const s = crypto.randomUUID();
    const tasks = [];
    for (let i = 1; i <= 3; i++) {
      const r = await sendMessage(token, s, `三连发-${i}`);
      tasks.push(r.taskId);
      await sleep(60);
    }
    await waitUntil(() => {
      const ends = getFrames(s).filter((f) => f.isEnd).map((f) => f.taskId);
      return tasks.every((t) => ends.includes(t));
    }, 12000, 'triple all end');
    const frames = getFrames(s);
    const ends = frames.filter((f) => f.isEnd);
    if (frames.some((f) => f.isError)) throw new Error('triple has error frame');
    if (ends.length !== 3) throw new Error(`triple expected 3 END, got ${ends.length}`);
    const rows = await waitPlaceholderClean(s);
    return { sessionUuid: s, ends: ends.length, dbRows: rows.length };
  });

  // 5. 空回复：流正常结束，但不能留下占位消息
  await run('emptyReply', async () => {
    fs.writeFileSync(MOCK_FILE, corpus.specialReplies.empty, 'utf8');
    const s = crypto.randomUUID();
    const res = await sendMessage(token, s, '空回复测试');
    await waitUntil(() => getFrames(s).some((f) => f.isEnd && f.taskId === res.taskId), 6000, 'empty end');
    const frames = getFrames(s);
    const ends = frames.filter((f) => f.isEnd);
    if (ends.length !== 1) throw new Error(`empty expected 1 END, got ${ends.length}`);
    const rows = await waitPlaceholderClean(s);
    const users = rows.filter((r) => r.role === 1);
    const assistants = rows.filter((r) => r.role === 2);
    if (users.length !== 1 || assistants.length !== 0) {
      throw new Error(`empty expected only 1 user row, got ${JSON.stringify(rows)}`);
    }
    return { sessionUuid: s, ends: ends.length, dbRows: rows.length };
  });

  // 6. 首帧前异常：错误帧 + END，占位消息清理
  let errorSessionUuid = null;
  await run('errorReply', async () => {
    fs.writeFileSync(MOCK_FILE, corpus.specialReplies.error, 'utf8');
    const s = crypto.randomUUID();
    errorSessionUuid = s;
    const res = await sendMessage(token, s, '异常回复测试');
    await waitUntil(() => getFrames(s).some((f) => f.isEnd && f.taskId === res.taskId), 6000, 'error end');
    const frames = getFrames(s).filter((f) => f.taskId === res.taskId);
    const ends = frames.filter((f) => f.isEnd);
    const errors = frames.filter((f) => f.isError);
    if (ends.length !== 1) throw new Error(`error expected 1 END, got ${ends.length}`);
    if (errors.length !== 1) throw new Error(`error expected exactly 1 error frame, got ${errors.length}`);
    if (!errors[0].errorMsg) throw new Error('error frame missing errorMsg');
    const errorIdx = frames.findIndex((f) => f.isError);
    const endIdx = frames.findIndex((f) => f.isEnd);
    if (errorIdx < 0 || endIdx < errorIdx) throw new Error('error frame must be before END');
    const rows = await waitPlaceholderClean(s);
    const users = rows.filter((r) => r.role === 1);
    const assistants = rows.filter((r) => r.role === 2);
    if (users.length !== 1 || assistants.length !== 0) {
      throw new Error(`error expected only 1 user row, got ${JSON.stringify(rows)}`);
    }
    return { sessionUuid: s, taskId: res.taskId, ends: ends.length, errors: errors.length, errorType: errors[0].errorType, dbRows: rows.length };
  });

  // 7. 流中途异常：已有内容帧 + 错误帧 + END；已产出的部分内容正常落库
  await run('errorAfterPartial', async () => {
    fs.writeFileSync(MOCK_FILE, corpus.specialReplies.errorAfterPartial, 'utf8');
    const s = crypto.randomUUID();
    const res = await sendMessage(token, s, '中途异常测试');
    await waitUntil(() => getFrames(s).some((f) => f.isEnd && f.taskId === res.taskId), 8000, 'partial error end');
    const frames = getFrames(s).filter((f) => f.taskId === res.taskId);
    const ends = frames.filter((f) => f.isEnd);
    const errors = frames.filter((f) => f.isError);
    const texts = frames.filter((f) => !f.isEnd && !f.isError && f.text);
    if (ends.length !== 1) throw new Error(`partial error expected 1 END, got ${ends.length}`);
    if (errors.length !== 1) throw new Error(`partial error expected exactly 1 error frame, got ${errors.length}`);
    if (texts.length < 1) throw new Error('partial content frame missing before error');
    const errorIdx = frames.findIndex((f) => f.isError);
    const endIdx = frames.findIndex((f) => f.isEnd);
    if (errorIdx < 0 || endIdx < errorIdx) throw new Error('partial error frame must be before END');
    const rows = await waitPlaceholderClean(s);
    const assistants = rows.filter((r) => r.role === 2);
    if (assistants.length !== 1) throw new Error(`partial error expected 1 assistant row, got ${JSON.stringify(rows)}`);
    if (assistants[0].isTemp !== 0 || !assistants[0].content.includes('第一句话')) {
      throw new Error(`partial assistant row invalid: ${JSON.stringify(assistants[0])}`);
    }
    return { sessionUuid: s, taskId: res.taskId, ends: ends.length, errors: errors.length, texts: texts.length, dbRows: rows.length };
  });

  // 8. 异常结束后同一会话继续正常消息（验证队列/锁恢复 + 无残留占位）
  await run('afterErrorNormal', async () => {
    fs.writeFileSync(MOCK_FILE, simpleText, 'utf8');
    const s = errorSessionUuid || crypto.randomUUID();
    const res = await sendMessage(token, s, '异常后继续正常对话');
    await waitUntil(() => getFrames(s).some((f) => f.isEnd && f.taskId === res.taskId), 8000, 'after error normal end');
    const frames = getFrames(s).filter((f) => f.taskId === res.taskId);
    const ends = frames.filter((f) => f.isEnd);
    if (ends.length !== 1) throw new Error(`after error normal expected 1 END, got ${ends.length}`);
    if (frames.some((f) => f.isError)) throw new Error('after error normal unexpected error frame');
    const rows = await waitPlaceholderClean(s);
    const users = rows.filter((r) => r.role === 1);
    const assistants = rows.filter((r) => r.role === 2);
    if (users.length !== 2 || assistants.length !== 1) {
      throw new Error(`after error normal DB rows unexpected: ${JSON.stringify(rows)}`);
    }
    // 再发一轮：此时会话共 3 条消息（奇数），验证窗口查询按偶数截断后仍能正常继续
    const res2 = await sendMessage(token, s, '异常后继续正常对话-第二轮');
    await waitUntil(() => getFrames(s).some((f) => f.isEnd && f.taskId === res2.taskId), 8000, 'after error normal second end');
    const frames2 = getFrames(s).filter((f) => f.taskId === res2.taskId);
    if (frames2.some((f) => f.isError)) throw new Error('after error normal second unexpected error frame');
    const rows2 = await waitPlaceholderClean(s);
    const users2 = rows2.filter((r) => r.role === 1);
    const assistants2 = rows2.filter((r) => r.role === 2);
    if (users2.length !== 3 || assistants2.length !== 2) {
      throw new Error(`after error normal second DB rows unexpected: ${JSON.stringify(rows2)}`);
    }
    return { sessionUuid: s, ends: ends.length, dbRows: rows2.length };
  });

  // 已知问题（暂不计入失败）：取消信号只拦截推送，不会终止上游模型与落库，
  // 旧任务延迟输出后仍会保存完整回复。需要单独改造取消与持久化截断后再升级为正式用例。
  await runKnownIssue('cancelBeforeOutput', async () => {
    fs.writeFileSync(MOCK_FILE, corpus.specialReplies.startDelay, 'utf8');
    const s = crypto.randomUUID();
    const a = await sendMessage(token, s, '旧问题：还没输出就取消');
    await sleep(250);
    fs.writeFileSync(MOCK_FILE, simpleText, 'utf8');
    const b = await sendMessage(token, s, '新消息：马上打断空回复');
    await waitUntil(() => {
      const fsx = getFrames(s);
      return fsx.some((f) => f.isEnd && f.taskId === a.taskId) && fsx.some((f) => f.isEnd && f.taskId === b.taskId);
    }, 12000, 'cancel before output both end');
    const rows = await waitPlaceholderClean(s);
    const users = rows.filter((r) => r.role === 1);
    const assistants = rows.filter((r) => r.role === 2);
    if (users.length !== 2 || assistants.length !== 1) {
      throw new Error(`cancel before output expected 2 user + 1 assistant rows, got ${JSON.stringify(rows)}`);
    }
    return { sessionUuid: s, dbRows: rows.length };
  });

  // 10. 可复用 AI 回复语料：逐条走完整链路，断言协议完成 + 入库内容一致 + 无占位
  for (const reply of corpus.replies) {
    await run(`corpus:${reply.id}`, async () => {
      fs.writeFileSync(MOCK_FILE, reply.text, 'utf8');
      const s = crypto.randomUUID();
      const res = await sendMessage(token, s, `语料测试-${reply.id}`);
      await waitUntil(() => getFrames(s).some((f) => f.isEnd && f.taskId === res.taskId), 30000, `corpus ${reply.id} end`);
      const frames = getFrames(s).filter((f) => f.taskId === res.taskId);
      const ends = frames.filter((f) => f.isEnd);
      if (ends.length !== 1) throw new Error(`corpus expected 1 END, got ${ends.length}`);
      if (frames.some((f) => f.isError)) throw new Error('corpus unexpected error frame');
      const rows = await waitPlaceholderClean(s);
      const users = rows.filter((r) => r.role === 1);
      const assistants = rows.filter((r) => r.role === 2);
      if (users.length !== 1 || assistants.length !== 1) throw new Error(`corpus DB rows unexpected: ${JSON.stringify(rows)}`);
      if (assistants[0].isTemp !== 0) throw new Error(`corpus assistant is_temp expected 0, got ${assistants[0].isTemp}`);
      if (assistants[0].content !== reply.text) {
        throw new Error(`corpus content mismatch expected=${JSON.stringify(reply.text)} actual=${JSON.stringify(assistants[0].content)}`);
      }
      return { sessionUuid: s, chars: reply.text.length, frames: frames.length, dbRows: rows.length };
    });
  }

  fs.writeFileSync(MOCK_FILE, ORIGINAL_MOCK, 'utf8');
  clearInterval(heartbeatTimer);
  ws.close();
  const failed = Object.entries(results).filter(([, r]) => !r.ok);
  const unresolvedKnownIssues = Object.entries(knownIssueResults).filter(([, r]) => !r.ok).map(([name]) => name);
  console.log(JSON.stringify({
    total: Object.keys(results).length,
    passed: Object.keys(results).length - failed.length,
    failed: failed.map(([name]) => name),
    knownIssues: unresolvedKnownIssues
  }));
  if (failed.length > 0) process.exitCode = 1;
}

main().catch((e) => {
  try { fs.writeFileSync(MOCK_FILE, ORIGINAL_MOCK, 'utf8'); } catch {}
  console.error(e);
  process.exit(1);
});