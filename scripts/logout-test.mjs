// 退出登录回归测试：AccessToken + RefreshToken 双吊销
// 用法：node scripts/logout-test.mjs
// 依赖本机 8080 后端 + 测试库测试账号 1001001@qq.com / 123456
const BASE = process.env.BASE || 'http://localhost:8080';
const EMAIL = process.env.TEST_EMAIL || '1001001@qq.com';
const PASSWORD = process.env.TEST_PASSWORD || '123456';

async function request(path, { method = 'GET', token, body } = {}) {
  const headers = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const res = await fetch(`${BASE}${path}`, {
    method,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined
  });
  const text = await res.text();
  let json;
  try { json = JSON.parse(text); } catch { json = { raw: text }; }
  return { httpStatus: res.status, json };
}

function assert(cond, msg, detail) {
  if (!cond) {
    console.error(`❌ ${msg}`, detail ?? '');
    process.exitCode = 1;
    throw new Error(msg);
  }
  console.log(`✅ ${msg}`);
}

async function login() {
  const r = await request('/api/user/quick-login', {
    method: 'POST',
    body: { email: EMAIL, password: PASSWORD, appType: 'AI_CHAT', rememberMe: false }
  });
  assert(r.json?.code === 200, '登录成功', r);
  const vo = r.json.data.refreshTokenVO;
  assert(!!vo?.accessToken && !!vo?.refreshToken, '拿到 accessToken + refreshToken', vo);
  return { accessToken: vo.accessToken, refreshToken: vo.refreshToken, userId: r.json.data.userId };
}

async function main() {
  console.log(`BASE=${BASE}`);
  console.log('\n[1] 登录获取双 Token');
  const first = await login();

  console.log('\n[2] 退出前 AccessToken 可访问受保护接口');
  const before = await request('/api/user/desensitize-email', { token: first.accessToken });
  assert(before.json?.code === 200, '退出前 accessToken 有效', before);

  console.log('\n[3] 调用退出登录（携带 AccessToken + RefreshToken）');
  const logoutRes = await request('/api/user/logout', {
    method: 'POST',
    token: first.accessToken,
    body: { refreshToken: first.refreshToken }
  });
  assert(logoutRes.json?.code === 200, '退出登录接口返回成功', logoutRes);

  console.log('\n[4] 旧 AccessToken 应被拉黑');
  const afterAccess = await request('/api/user/desensitize-email', { token: first.accessToken });
  assert(afterAccess.json?.code !== 200, '旧 accessToken 已被拒绝', afterAccess);
  console.log('   响应:', JSON.stringify(afterAccess.json));

  console.log('\n[5] 旧 RefreshToken 应被拉黑');
  const afterRefresh = await request('/api/user/refresh-token', {
    method: 'POST',
    token: first.refreshToken,
    body: { rememberMe: false, oldAccessToken: first.accessToken, expireTime: 60000 }
  });
  assert(afterRefresh.json?.code !== 200, '旧 refreshToken 已被拒绝', afterRefresh);
  console.log('   响应:', JSON.stringify(afterRefresh.json));

  console.log('\n[6] 退出后重新登录应正常');
  const second = await login();
  const newAccess = await request('/api/user/desensitize-email', { token: second.accessToken });
  assert(newAccess.json?.code === 200, '重新登录的新 accessToken 可用', newAccess);

  console.log('\n🎉 退出登录全链路测试通过');
}

main().catch((e) => {
  console.error('\n测试失败：', e.message);
  process.exit(1);
});