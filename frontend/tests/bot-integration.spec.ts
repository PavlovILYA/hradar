import { test, expect, type Page } from './fixtures';

const source = { key: 'synthetic-private', chatId: -1001, title: 'Synthetic private source', scope: { kind: 'CHAT' }, type: 'SUPERGROUP', access: 'AVAILABLE' };
const initial = () => ({ configured: true, enabled: true, identity: { id: 8, username: 'synthetic_bot', name: 'Synthetic bot' },
  owner: { id: 12345, name: 'Synthetic owner', username: 'synthetic_owner', role: 'owner', connected: false }, users: [], invitations: [], legacy: false,
  contentSources: [] as typeof source[], availableContentSources: [source], deliveryEnabled: false,
  status: { state: 'starting', notice: null, allowedUsers: 1, registeredUsers: 0, delivery: { pending: 2, sent: 3, failed: 1 }, retryAt: 0, lastPollAt: 0, lastIdentityAt: 0, lastSendAt: 0, pollRetryAt: 0, deliveryRetryAt: 0,
    lastFailure: { operation: 'POLL', category: 'TLS', code: 0, at: 1796112000000, retryAt: 1796112060000, message: 'Untrusted diagnostic text' } },
});
async function fixture(page: Page) {
  const settings = initial();
  const writes: { path: string; body: any }[] = [];
  await page.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname;
    const reply = (json: unknown) => route.fulfill({ json });
    if (path === '/api/events') return route.abort();
    if (route.request().method() !== 'GET') {
      writes.push({ path, body: route.request().postData() ? route.request().postDataJSON() : null });
      expect(route.request().headers()['x-hradar-csrf']).toBe('synthetic-csrf');
    }
    if (path === '/api/integrations/bot/settings') return reply(settings);
    if (path === '/api/integrations/bot/probe') return reply({ ok: true, checkedAt: 1796112100000, identity: settings.identity, failure: null });
    if (path === '/api/integrations/bot/content') {
      const body = route.request().postDataJSON();
      settings.contentSources = body.sourceKeys.length ? [source] : [];
      settings.deliveryEnabled = body.deliveryEnabled;
      return reply(settings);
    }
    if (path === '/api/onboarding') return reply({ csrfToken: 'synthetic-csrf' });
    if (path === '/api/telegram/status') return reply({ authorized: true, authorizationState: 'Ready', connectionState: 'Ready' });
    if (path === '/api/notifications') return reply({ items: [], unread: 0, cursor: null });
    if (path === '/api/sources' || path === '/api/source-catalog') return reply({ items: [] });
    if (path === '/api/workspace/desktop') return reply({ enabled: false });
    if (path === '/api/projects') return reply({ items: [], total: 0 });
    return reply([]);
  });
  await page.goto('/');
  await page.getByRole('navigation', { name: 'Основная навигация' }).getByRole('button', { name: 'Telegram Bot', exact: true }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Telegram Bot');
  return { settings, writes };
}

test('bot diagnostics separate saved identity, polling and owner start; saved probe sends no messages', async ({ page }) => {
  const { writes } = await fixture(page);
  const bot = page.getByRole('region', { name: 'Интеграции Bot API' });
  await expect(bot).toContainText('Текущий Telegram-профиль');
  await expect(bot).toContainText('Ожидает /start');
  await expect(bot).toContainText('Успешный опрос ещё не подтверждён');
  await expect(bot).toContainText('Ошибка защищённого соединения');
  await expect(bot).not.toContainText('Untrusted diagnostic text');
  await bot.getByRole('button', { name: 'Проверить сохранённое подключение', exact: true }).click();
  await expect(bot).toContainText('Личность бота подтверждена');
  await expect(bot).toContainText('Успешный опрос ещё не подтверждён');
  expect(writes).toEqual([{ path: '/api/integrations/bot/probe', body: null }]);
  await expect(bot.getByLabel('Токен бота', { exact: true })).toHaveValue('');
  await expect(bot).toContainText('кнопками меню');
});

test('owner content grants and automatic delivery require explicit separate choices and can be revoked', async ({ page }) => {
  const { writes } = await fixture(page);
  const bot = page.getByRole('region', { name: 'Интеграции Bot API' });
  await expect(bot).toContainText('через Bot API');
  await expect(bot).toContainText('Документы');
  await expect(bot).toContainText('Гости');
  await bot.getByRole('checkbox', { name: source.title, exact: true }).check();
  await expect(bot.getByRole('checkbox', { name: 'Доставлять новые совпадения владельцу', exact: true })).not.toBeChecked();
  expect(writes).toHaveLength(0);
  await bot.getByRole('checkbox', { name: 'Доставлять новые совпадения владельцу', exact: true }).check();
  await bot.getByRole('button', { name: 'Сохранить доступ владельца', exact: true }).click();
  await expect.poll(() => writes.length).toBe(1);
  expect(writes[0]).toEqual({ path: '/api/integrations/bot/content', body: { sourceKeys: [source.key], deliveryEnabled: true } });
  await bot.getByRole('checkbox', { name: source.title, exact: true }).uncheck();
  await bot.getByRole('button', { name: 'Сохранить доступ владельца', exact: true }).click();
  await expect.poll(() => writes.length).toBe(2);
  expect(writes[1].body).toEqual({ sourceKeys: [], deliveryEnabled: false });
  await expect(bot.getByRole('checkbox', { name: 'Доставлять новые совпадения владельцу', exact: true })).not.toBeChecked();
});

test('safe probe failures and refreshed successful stages retain unsaved consent choices', async ({ page }) => {
  const { settings } = await fixture(page);
  const bot = page.getByRole('region', { name: 'Интеграции Bot API' });
  await page.route('**/api/integrations/bot/probe', route => route.fulfill({ json: { ok: false, checkedAt: 1796112100000, identity: null,
    failure: { operation: 'GET_ME', category: 'API', code: 401, at: 1796112100000, retryAt: 0, message: 'synthetic secret diagnostic' } } }));
  await bot.getByRole('button', { name: 'Проверить сохранённое подключение', exact: true }).click();
  await expect(bot).toContainText('проверьте или замените токен');
  await expect(bot).not.toContainText('synthetic secret diagnostic');
  await bot.getByRole('checkbox', { name: source.title, exact: true }).check();
  settings.owner.connected = true;
  settings.status.lastPollAt = 1796112100000;
  settings.status.lastSendAt = 1796112100000;
  settings.status.state = 'running';
  await bot.getByRole('button', { name: 'Обновить состояние бота', exact: true }).click();
  await expect(bot).toContainText('Опрос Telegram активен');
  await expect(bot).toContainText('Открыл бота');
  await expect(bot).not.toContainText('Успешный опрос ещё не подтверждён');
  await expect(bot.getByRole('checkbox', { name: source.title, exact: true })).toBeChecked();
  await page.setViewportSize({ width: 390, height: 844 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
