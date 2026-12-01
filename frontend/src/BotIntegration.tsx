import { useEffect, useState } from 'react';
import { request } from './api';

interface BotFailure { operation: string; category: string; code: number; at: number; retryAt: number }
interface BotProbe { ok: boolean; checkedAt: number; identity: BotIdentity | null; failure: BotFailure | null }
interface ContentSource { key: string; title: string; scopeTitle?: string | null }
interface BotStatus {
  state: 'disabled' | 'blocked' | 'starting' | 'running' | 'error'; notice: string | null;
  allowedUsers: number; registeredUsers: number; delivery: { pending: number; sent: number; failed: number };
  retryAt: number; lastPollAt: number; lastIdentityAt?: number; lastSendAt?: number; pollRetryAt?: number; deliveryRetryAt?: number; lastFailure?: BotFailure | null;
}
interface BotIdentity { id: number; username: string; name: string }
interface User { id: number; name: string; username: string | null; role: string; connected: boolean }
interface Invitation { id: string; expiresAt: number }
interface Settings { status: BotStatus; configured: boolean; enabled: boolean; identity: BotIdentity | null; owner: User | null; users: User[]; invitations: Invitation[]; legacy: boolean; contentSources?: ContentSource[]; availableContentSources?: ContentSource[]; deliveryEnabled?: boolean }
interface InvitationLink extends Invitation { url: string }

const labels: Record<BotStatus['state'], string> = {
  disabled: 'Бот выключен', blocked: 'Бот требует настройки', starting: 'Подключаемся к Telegram',
  running: 'Опрос Telegram активен', error: 'Боту требуется внимание',
};
const operations: Record<string, string> = { GET_ME: 'Проверка личности бота', POLL: 'Опрос Telegram', SEND: 'Отправка сообщения', CALLBACK: 'Ответ на кнопку' };
const failures: Record<string, string> = { DNS: 'Не удалось определить адрес Telegram', TLS: 'Ошибка защищённого соединения', CONNECT_TIMEOUT: 'Истекло время подключения', REQUEST_TIMEOUT: 'Истекло время запроса', NETWORK: 'Сетевая ошибка', HTTP: 'Ошибка HTTP', API: 'Telegram отклонил запрос', INVALID_RESPONSE: 'Неожиданный ответ Telegram', LOCAL: 'Локальная ошибка' };
const timestamp = (value?: number) => value ? new Date(value).toLocaleString('ru-RU') : 'Ещё не подтверждено';
function failureText(failure: BotFailure) {
  const hint = failure.code === 401 ? ' · проверьте или замените токен' : failure.code === 409 ? ' · остановите другой опрос этого бота или webhook' : failure.code === 429 ? ' · дождитесь разрешённого времени повтора' : '';
  return `${operations[failure.operation] || 'Запрос к Telegram'}: ${failures[failure.category] || 'Ошибка подключения'}${failure.code > 0 ? ` · код ${failure.code}` : ''}${hint}`;
}
export function BotIntegration() {
  const [settings, setSettings] = useState<Settings | null>(null);
  const [csrf, setCsrf] = useState('');
  const [token, setToken] = useState('');
  const [checked, setChecked] = useState<BotIdentity | null>(null);
  const [username, setUsername] = useState('');
  const [found, setFound] = useState<User | null>(null);
  const [invite, setInvite] = useState<InvitationLink | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [probe, setProbe] = useState<BotProbe | null>(null);
  const [sourceKeys, setSourceKeys] = useState<string[] | null>(null);
  const [deliveryEnabled, setDeliveryEnabled] = useState<boolean | null>(null);

  async function load() {
    setSettings(await request<Settings>('/api/integrations/bot/settings'));
  }
  useEffect(() => {
    void load().catch(e => setError((e as Error).message));
    void request<{ csrfToken: string }>('/api/onboarding').then(v => setCsrf(v.csrfToken)).catch(() => {});
    const timer = window.setInterval(() => { void load().catch(() => {}); }, 10_000);
    return () => window.clearInterval(timer);
  }, []);
  useEffect(() => {
    if (invite && settings && !settings.invitations.some(item => item.id === invite.id)) setInvite(null);
  }, [settings, invite]);
  async function act<T>(path: string, method: string, body?: unknown): Promise<T> {
    setBusy(true); setError('');
    try {
      const result = await request<T>(path, undefined, { method, headers: { 'Content-Type': 'application/json', 'X-Hradar-CSRF': csrf }, body: body === undefined ? undefined : JSON.stringify(body) });
      await load(); return result;
    } catch (e) { setError((e as Error).message); throw e; }
    finally { setBusy(false); }
  }
  const run = (task: () => Promise<unknown>) => { void task().catch(() => {}); };
  const status = settings?.status;
  const selectedKeys = sourceKeys ?? settings?.contentSources?.map(source => source.key) ?? [];
  const delivery = deliveryEnabled ?? settings?.deliveryEnabled ?? false;
  const sources = [...(settings?.availableContentSources ?? []), ...(settings?.contentSources ?? []).filter(source => !settings?.availableContentSources?.some(item => item.key === source.key))];
  const botUrl = settings?.identity?.username ? `https://t.me/${settings.identity.username}` : null;
  return <section className="mcp-integration" aria-label="Интеграции Bot API">
    <h2>Telegram Bot</h2>
    {error && <p className="error" role="alert">{error}</p>}
    {settings?.owner && <p>Текущий Telegram-профиль: <strong>{settings.owner.name || `ID ${settings.owner.id}`}</strong> · ID {settings.owner.id}{settings.owner.username ? ` · @${settings.owner.username}` : ''}. Настройки бота относятся к этому профилю.</p>}
    <h3>Подключение бота</h3>
    <p>Создайте бота через <a href="https://t.me/BotFather" target="_blank" rel="noreferrer">@BotFather</a>, скопируйте выданный токен и вставьте его ниже.</p>
    <label htmlFor="bot-token">Токен бота</label>
    <input id="bot-token" type="password" value={token} onChange={e => { setToken(e.target.value); setChecked(null); }} autoComplete="off" placeholder={settings?.configured ? 'Новый токен для замены' : 'Вставьте токен'} />
    <div className="template-actions">
      <button className="secondary-button" disabled={busy || !csrf || !token.trim()} onClick={() => run(async () => setChecked(await act<BotIdentity>('/api/integrations/bot/check', 'POST', { token: token.trim() })))}>Проверить токен</button>
      <button className="primary-button" disabled={busy || !csrf || !checked} onClick={() => run(async () => { await act<Settings>('/api/integrations/bot/connection', 'PUT', { token: token.trim() }); setToken(''); setChecked(null); setProbe(null); })}>{settings?.configured ? 'Заменить подключение' : 'Сохранить подключение'}</button>
    </div>
    {checked && <p>Найден бот: <strong>{checked.name || checked.username}</strong> · @{checked.username}</p>}
    {settings?.identity && <p>Подключён: <strong>{settings.identity.name || settings.identity.username}</strong> · @{settings.identity.username}. Токен сохранён локально и здесь не показывается.</p>}
    {settings?.legacy && <p className="helper">Бот запущен через прежние локальные настройки. Вставьте его токен здесь, чтобы перейти на управление через интерфейс.</p>}
    {settings?.configured && <button className="secondary-button" disabled={busy || !csrf} onClick={() => run(() => act<Settings>('/api/integrations/bot/enabled', 'PUT', { enabled: !settings.enabled }))}>{settings.enabled ? 'Выключить бота' : 'Включить бота'}</button>}
    {settings?.configured && <p>Настройка: {settings.enabled ? 'бот включён' : 'бот выключен'}. Сохранённое подключение само по себе не подтверждает опрос и доставку.</p>}
    {settings?.configured && <button className="secondary-button" disabled={busy || !csrf} onClick={() => run(async () => setProbe(await act<BotProbe>('/api/integrations/bot/probe', 'POST')))}>Проверить сохранённое подключение</button>}
    <p className="helper">Проверка запрашивает только личность бота: без опроса сообщений и тестовой отправки.</p>
    {probe && <p role="status">{probe.ok ? `Личность бота подтверждена${probe.identity?.username ? ` · @${probe.identity.username}` : ''}` : probe.failure ? failureText(probe.failure) : 'Не удалось проверить подключение'} · {timestamp(probe.checkedAt)}</p>}
    {status && <p role="status"><strong>{labels[status.state]}</strong>{status.notice ? ` · ${status.notice}` : ''}</p>}
    {status && !status.lastPollAt && <p className="helper">Успешный опрос ещё не подтверждён.</p>}
    {botUrl && settings?.enabled && <p><a href={botUrl} target="_blank" rel="noreferrer">Открыть бота</a> и отправьте ему /start в личном чате, затем пользуйтесь кнопками меню. Telegram не позволяет боту написать вам первым.</p>}

    <h3>Доступ владельца к источникам</h3>
    <p>Выбранные источники разрешают поиск и чтение публикаций только владельцу текущего профиля в личном чате с ботом. Текст, включая частные публикации, будет передаваться Telegram через Bot API. Выбирайте только источники, для которых у вас есть право на такую передачу.</p>
    <p className="helper">Документы и их содержимое автоматически не передаются. Гости не получают доступ к этим источникам; их прежний доступ к разрешённым публичным данным сохраняется.</p>
    {settings?.owner ? <>
      {sources.length ? <fieldset disabled={busy}><legend>Источники для владельца (до 10)</legend>{sources.map(source => <label key={source.key}><input type="checkbox" checked={selectedKeys.includes(source.key)} disabled={!selectedKeys.includes(source.key) && selectedKeys.length >= 10} onChange={event => {
        const keys = event.target.checked ? [...selectedKeys, source.key] : selectedKeys.filter(key => key !== source.key);
        setSourceKeys(keys); if (!keys.length) setDeliveryEnabled(false);
      }} />{source.title}{source.scopeTitle ? ` · ${source.scopeTitle}` : ''}</label>)}</fieldset> : <p className="helper">Нет доступных сохранённых источников. Добавьте нужный источник в управлении чатами.</p>}
      <label><input type="checkbox" disabled={busy || !selectedKeys.length} checked={delivery && selectedKeys.length > 0} onChange={event => setDeliveryEnabled(event.target.checked)} />Доставлять новые совпадения владельцу</label>
      <p className="helper">Автоматическая доставка — отдельное согласие для выбранных источников. Нужны включённый бот и /start владельца; история не рассылается.</p>
      <button className="secondary-button" disabled={busy || !csrf || sourceKeys === null && deliveryEnabled === null} onClick={() => run(async () => {
        await act<Settings>('/api/integrations/bot/content', 'PUT', { sourceKeys: selectedKeys, deliveryEnabled: delivery && selectedKeys.length > 0 });
        setSourceKeys(null); setDeliveryEnabled(null);
      })}>Сохранить доступ владельца</button>
    </> : <p className="helper">Сначала подтвердите владельца текущего Telegram-профиля.</p>}

    <h3>Пользователи</h3>
    {!settings?.owner && <p className="helper">Чтобы основной аккаунт получил доступ автоматически, завершите вход в Telegram в hradar и включите бота.</p>}
    {settings?.owner && <p>Основной аккаунт: <strong>{settings.owner.name || `ID ${settings.owner.id}`}</strong> · ID {settings.owner.id}{settings.owner.username ? ` · @${settings.owner.username}` : ''} · {settings.owner.connected ? 'Открыл бота' : 'Ожидает /start'}</p>}
    {settings?.users.map(user => <div className="template-actions" key={user.id}><span>{user.name || 'Пользователь'} · ID {user.id}{user.username ? ` · @${user.username}` : ''} · {user.connected ? 'Открыл бота' : 'Ожидает /start'}</span><button className="secondary-button" disabled={busy || !csrf} onClick={() => run(() => act<Settings>(`/api/integrations/bot/users/${user.id}`, 'DELETE'))}>Отозвать доступ</button></div>)}
    {settings?.enabled && <>
      <p>Приглашение работает и для аккаунта без публичного имени. Оно действует 10 минут и подходит одному человеку.</p>
      <button className="secondary-button" disabled={busy || !csrf} onClick={() => run(async () => setInvite(await act<InvitationLink>('/api/integrations/bot/invitations', 'POST')))}>Пригласить пользователя</button>
      {invite && <p><a href={invite.url} target="_blank" rel="noreferrer">Открыть приглашение</a> · <button className="text-button" onClick={() => run(() => navigator.clipboard.writeText(invite.url))}>Скопировать ссылку</button> · до {new Date(invite.expiresAt).toLocaleTimeString('ru-RU')}</p>}
      {settings.invitations.map(item => <div className="template-actions" key={item.id}><span>Приглашение до {new Date(item.expiresAt).toLocaleString('ru-RU')}</span><button className="secondary-button" disabled={busy || !csrf} onClick={() => run(async () => { await act<Settings>(`/api/integrations/bot/invitations/${item.id}`, 'DELETE'); if (invite?.id === item.id) setInvite(null); })}>Отозвать приглашение</button></div>)}
      <form onSubmit={e => { e.preventDefault(); run(async () => setFound(await act<User>('/api/integrations/bot/users/lookup', 'POST', { username }))); }}><label htmlFor="bot-user">Добавить по @username</label><input id="bot-user" value={username} onChange={e => { setUsername(e.target.value); setFound(null); }} placeholder="@username" required /><button className="secondary-button" disabled={busy || !csrf}>Найти пользователя</button></form>
      {found && <p>Найден: {found.name || 'Пользователь'} · @{found.username || username.replace(/^@/, '')} · ID {found.id}. <button className="secondary-button" disabled={busy || !csrf} onClick={() => run(async () => { await act<Settings>('/api/integrations/bot/users', 'POST', { username, id: found.id }); setFound(null); setUsername(''); })}>Подтвердить доступ</button></p>}
      <p className="helper">Если поиск не нашёл аккаунт, отправьте приглашение. Для получения сообщений человек должен открыть бота и отправить /start.</p>
    </>}

    <h3>Работа бота</h3>
    {status && <><dl><dt>Подключились к боту</dt><dd>{status.registeredUsers}</dd><dt>Ожидают отправки</dt><dd>{status.delivery.pending}</dd><dt>Отправлено</dt><dd>{status.delivery.sent}</dd><dt>Не доставлено</dt><dd>{status.delivery.failed}</dd></dl>
      {status.retryAt > Date.now() && <p>Повторим после {new Date(status.retryAt).toLocaleString('ru-RU')}</p>}
      <p className="helper">Личность бота проверена: {timestamp(status.lastIdentityAt)}<br />Последний успешный опрос: {timestamp(status.lastPollAt)}<br />Последняя успешная отправка: {timestamp(status.lastSendAt)}</p>
      {status.lastFailure && <p role="alert">{failureText(status.lastFailure)} · {timestamp(status.lastFailure.at)}{status.lastFailure.retryAt > Date.now() ? ` · повтор после ${timestamp(status.lastFailure.retryAt)}` : ''}</p>}
      {!!status.pollRetryAt && status.pollRetryAt > Date.now() && <p>Повтор опроса после {timestamp(status.pollRetryAt)}</p>}
      {!!status.deliveryRetryAt && status.deliveryRetryAt > Date.now() && <p>Повтор доставки после {timestamp(status.deliveryRetryAt)}</p>}</>}
    <button className="secondary-button" disabled={busy} onClick={() => run(load)}>Обновить состояние бота</button>
    <p className="helper">Бот работает, пока hradar запущен. Отправьте /start и пользуйтесь кнопками меню: обзор, совпадения, поиск, сохранённые поиски, публикации и настройки.</p>
  </section>;
}
