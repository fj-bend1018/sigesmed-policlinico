export interface PortalNotification {
  id: string;
  title: string;
  detail: string;
  link: string;
  tone: 'emerald' | 'gold';
}

const NOTIF_STORAGE_PREFIX = 'sigesmed_notif_read_';

export function loadReadNotificationIds(scopeKey: string): Set<string> {
  if (!scopeKey) return new Set();
  try {
    const raw = window.localStorage.getItem(`${NOTIF_STORAGE_PREFIX}${scopeKey}`);
    if (!raw) return new Set();
    const list = JSON.parse(raw);
    return Array.isArray(list) ? new Set(list.filter((item): item is string => typeof item === 'string')) : new Set();
  } catch {
    return new Set();
  }
}

export function persistReadNotificationIds(scopeKey: string, ids: Set<string>): void {
  if (!scopeKey) return;
  try {
    const recent = Array.from(ids).slice(-80);
    window.localStorage.setItem(`${NOTIF_STORAGE_PREFIX}${scopeKey}`, JSON.stringify(recent));
  } catch {
    // Ignorar si almacenamiento local no está disponible
  }
}
