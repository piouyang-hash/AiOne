// 临时大测试脚本：在 AiOneTest 上验证取消闸门修复（只用于实验）。
import fs from 'node:fs';
import crypto from 'node:crypto';

const BASE = 'http://localhost:8080';
const WS_URL = 'ws://localhost:8094/ws';
const USER_ID = 1001;
const MOCK_FILE = 'C:\\Users\\Administrator\\IdeaProjects\\AiOneTest\\mock-ai-reply.txt';
const ORIGINAL_MOCK = fs.readFileSync(MOCK_FILE, 'utf8');

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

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
  const sessionUuid = body.sessionUuid
    ?? contentObj?.sessionUuid;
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

function delay(ms) { return sleep(ms); }

async function main() {
  const token = await login();
  const sessions = new Map(); // sessionUuid -> frames[]
  const waiters = [];
  const ws = new WebSocket(WS_URL);

  await new Promise((resolve, reject) => {
    ws.addEventListener('open', () => {
      ws.send(`bind|${USER_ID}|AI_CHAT`);
      resolve();
    });
    ws.addEventListener('error', reject, { once: true });
  });

  ws.addEventListener('message', (ev) => {
    const f = parseFrame(ev.data);
    if (!f || !f.sessionUuid) return;
    const list = sessions.get(f.sessionUuid) || [];
    list.push({ t: Date.now(), ...f });
    sessions.set(f.sessionUuid, list);
    for (const w of waiters) w();
  });

  await sleep(500);

  const getFrames = (s) => sessions.get(s) || [];
  async function waitUntil(pred, timeoutMs, label) {
    const end = Date.now() + timeoutMs;
    while (Date.now() < end) {
      if (pred()) return;
      await new Promise((resolve) => {
        const timer = setTimeout(resolve, 25);
        waiters.push(() => { clearTimeout(timer); resolve(); });
      });
    }
    throw new Error('timeout waiting: ' + label);
  }

  const results = {};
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
  const partialErrorText =
    '__ERROR_AFTER__第一句话已经完整说完并且长度肯定足够触发文本切分处理。第二句话还没说完就发生异常';

  // 1. 普通单条消息
  await run('normal', async () => {
    fs.writeFileSync(MOCK_FILE, simpleText, 'utf8');
    const s = crypto.randomUUID();
    const res = await sendMessage(token, s, '普通测试');
    await waitUntil(() => getFrames(s).some(f => f.isEnd && f.taskId === res.taskId), 8000, 'normal end');
    const frames = getFrames(s);
    const ends = frames.filter(f => f.isEnd);
    const first = frames.find(f => f.isFirst);
    const contentFrames = frames.filter(f => !f.isEnd);
    if (ends.length !== 1) throw new Error(`expected 1 END, got ${ends.length}`);
    if (!first) throw new Error('missing first frame');
    if (frames.some(f => f.isError)) throw new Error('unexpected error frame');
    return { sessionUuid: s, taskId: res.taskId, frames: frames.length, ends: ends.length, contentFrames: contentFrames.length, firstText: first.text.slice(0, 20) };
  });

  // 2. 句中取消：新消息在旧回复首句后立刻发出，旧任务最多再多推 2 个内容分片 + 恰好 1 个 END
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
      return fsx.some(f => f.isEnd && f.taskId === aTask) && fsx.some(f => f.isEnd && f.taskId === bTask);
    }, 10000, 'both tasks end');
    ws.removeEventListener('message', oldHandler);

    const frames = getFrames(s);
    const aFrames = frames.filter(f => f.taskId === aTask);
    const bFrames = frames.filter(f => f.taskId === bTask);
    const aContentAfterSplit = aFrames.filter((f, idx) => {
      // 相对于 splitIndex 之后到达的帧，仅统计非 END
      return !f.isEnd && f.t > (frames[splitIndex - 1]?.t ?? 0);
    });
    const aEnds = aFrames.filter(f => f.isEnd);
    const bEnds = bFrames.filter(f => f.isEnd);
    const aText = aContentAfterSplit.map(f => f.text).join('|');
    if (aEnds.length !== 1) throw new Error(`old task expected 1 END, got ${aEnds.length}`);
    if (bEnds.length !== 1) throw new Error(`new task expected 1 END, got ${bEnds.length}`);
    if (aContentAfterSplit.length > 2) throw new Error(`old task pushed too many chunks after cancel: ${aContentAfterSplit.length}`);
    if (aText.includes('第四句话')) throw new Error('old task pushed forbidden 4th sentence');
    if (aFrames.some(f => f.isError) || bFrames.some(f => f.isError)) throw new Error('unexpected error frame');
    return {
      sessionUuid: s,
      aTaskId: aTask,
      bTaskId: bTask,
      aEnds: aEnds.length,
      bEnds: bEnds.length,
      aFramesAfterCancel: aContentAfterSplit.length,
      aAfterText: aContentAfterSplit.map(f => f.text.slice(0, 18)),
      aHasFourth: aText.includes('第四句话')
    };
  });

  // 3. 末尾边界：旧回复只剩 END 时打断，验证不会出现双 END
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
      return fsx.some(f => f.isEnd && f.taskId === aTask) && fsx.some(f => f.isEnd && f.taskId === bTask);
    }, 12000, 'tail both tasks end');
    ws.removeEventListener('message', oldHandler);

    const frames = getFrames(s);
    const aFrames = frames.filter(f => f.taskId === aTask);
    const bFrames = frames.filter(f => f.taskId === bTask);
    const aEnds = aFrames.filter(f => f.isEnd);
    const bEnds = bFrames.filter(f => f.isEnd);
    if (aEnds.length !== 1) throw new Error(`tail cancel expected 1 END for old task, got ${aEnds.length}`);
    if (bEnds.length !== 1) throw new Error(`new task expected 1 END, got ${bEnds.length}`);
    return { sessionUuid: s, aTaskId: aTask, bTaskId: bTask, aFrames: aFrames.length, aEnds: aEnds.length, bEnds: bEnds.length };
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
      const ends = getFrames(s).filter(f => f.isEnd).map(f => f.taskId);
      return tasks.every(t => ends.includes(t));
    }, 10000, 'triple all end');
    const frames = getFrames(s);
    const ends = frames.filter(f => f.isEnd);
    if (frames.some(f => f.isError)) throw new Error('triple has error frame');
    if (ends.length !== 3) throw new Error(`triple expected 3 END, got ${ends.length}`);
    return { sessionUuid: s, taskIds: tasks, frames: frames.length, ends: ends.length };
  });

  // 5. 空回复
  await run('emptyReply', async () => {
    fs.writeFileSync(MOCK_FILE, '__EMPTY__', 'utf8');
    const s = crypto.randomUUID();
    const res = await sendMessage(token, s, '空回复测试');
    await waitUntil(() => getFrames(s).some(f => f.isEnd && f.taskId === res.taskId), 6000, 'empty end');
    const frames = getFrames(s);
    const ends = frames.filter(f => f.isEnd);
    if (ends.length !== 1) throw new Error(`empty expected 1 END, got ${ends.length}`);
    return { sessionUuid: s, taskId: res.taskId, frames: frames.length, ends: ends.length };
  });

  // 6. 异常回复（首帧前直接异常）
  let errorSessionUuid = null;
  await run('errorReply', async () => {
    fs.writeFileSync(MOCK_FILE, '__ERROR__', 'utf8');
    const s = crypto.randomUUID();
    errorSessionUuid = s;
    const res = await sendMessage(token, s, '异常回复测试');
    await waitUntil(() => getFrames(s).some(f => f.isEnd && f.taskId === res.taskId), 6000, 'error end');
    const frames = getFrames(s).filter(f => f.taskId === res.taskId);
    const ends = frames.filter(f => f.isEnd);
    const errors = frames.filter(f => f.isError);
    if (ends.length !== 1) throw new Error(`error expected 1 END, got ${ends.length}`);
    if (errors.length !== 1) throw new Error(`error expected exactly 1 error frame, got ${errors.length}`);
    if (!errors[0].errorMsg) throw new Error('error frame missing errorMsg');
    const errorIdx = frames.findIndex(f => f.isError);
    const endIdx = frames.findIndex(f => f.isEnd);
    if (errorIdx < 0 || endIdx < errorIdx) throw new Error('error frame must be before END');
    return { sessionUuid: s, taskId: res.taskId, frames: frames.length, ends: ends.length, errors: errors.length, errorType: errors[0].errorType, errorMsg: errors[0].errorMsg };
  });

  // 7. 流中途异常：先输出部分内容再失败，必须收到内容帧 + 错误帧 + 恰好 1 个 END
  await run('errorAfterPartial', async () => {
    fs.writeFileSync(MOCK_FILE, partialErrorText, 'utf8');
    const s = crypto.randomUUID();
    const res = await sendMessage(token, s, '中途异常测试');
    await waitUntil(() => getFrames(s).some(f => f.isEnd && f.taskId === res.taskId), 8000, 'partial error end');
    const frames = getFrames(s).filter(f => f.taskId === res.taskId);
    const ends = frames.filter(f => f.isEnd);
    const errors = frames.filter(f => f.isError);
    const texts = frames.filter(f => !f.isEnd && !f.isError && f.text);
    if (ends.length !== 1) throw new Error(`partial error expected 1 END, got ${ends.length}`);
    if (errors.length !== 1) throw new Error(`partial error expected exactly 1 error frame, got ${errors.length}`);
    if (!errors[0].errorMsg) throw new Error('partial error frame missing errorMsg');
    if (texts.length < 1) throw new Error('partial content frame missing before error');
    const errorIdx = frames.findIndex(f => f.isError);
    const endIdx = frames.findIndex(f => f.isEnd);
    if (errorIdx < 0 || endIdx < errorIdx) throw new Error('partial error frame must be before END');
    return { sessionUuid: s, taskId: res.taskId, frames: frames.length, ends: ends.length, errors: errors.length, texts: texts.length, errorType: errors[0].errorType };
  });

  // 8. 异常结束后，同一会话继续发送正常消息，验证队列和锁已经恢复
  await run('afterErrorNormal', async () => {
    fs.writeFileSync(MOCK_FILE, simpleText, 'utf8');
    const s = errorSessionUuid || crypto.randomUUID();
    const res = await sendMessage(token, s, '异常后继续正常对话');
    await waitUntil(() => getFrames(s).some(f => f.isEnd && f.taskId === res.taskId), 8000, 'after error normal end');
    const frames = getFrames(s).filter(f => f.taskId === res.taskId);
    const ends = frames.filter(f => f.isEnd);
    if (ends.length !== 1) throw new Error(`after error normal expected 1 END, got ${ends.length}`);
    if (frames.some(f => f.isError)) throw new Error('after error normal unexpected error frame');
    const texts = frames.filter(f => !f.isEnd && !f.isError && f.text);
    if (texts.length < 1) throw new Error('after error normal missing content frame');
    return { sessionUuid: s, taskId: res.taskId, frames: frames.length, ends: ends.length, texts: texts.length };
  });

  fs.writeFileSync(MOCK_FILE, ORIGINAL_MOCK, 'utf8');
  ws.close();
  console.log('SUMMARY ' + JSON.stringify(results));
  console.log('SESSION_UUIDS ' + JSON.stringify(Object.values(results).map(r => r.sessionUuid).filter(Boolean)));
  if (Object.values(results).some(r => !r.ok)) process.exitCode = 1;
}

main().catch((e) => {
  try { fs.writeFileSync(MOCK_FILE, ORIGINAL_MOCK, 'utf8'); } catch {}
  console.error(e);
  process.exit(1);
});