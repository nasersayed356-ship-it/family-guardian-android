export function validatePolicy(body) {
  const b = body && typeof body === 'object' && !Array.isArray(body) ? body : {};
  const limit = b.dailyLimitMinutes;
  if (!Number.isInteger(limit) || limit < 0 || limit > 1440) {
    return { ok: false, error: 'الحد اليومي يجب أن يكون من 0 إلى 1440 دقيقة' };
  }
  const validTime = value => value === null || value === undefined ||
    (typeof value === 'string' && /^([01]\\d|2[0-3]):[0-5]\\d$/.test(value));
  if (!validTime(b.quietStart) || !validTime(b.quietEnd) ||
      ((b.quietStart == null) !== (b.quietEnd == null))) {
    return { ok: false, error: 'حدد بداية ونهاية فترة الهدوء بصيغة HH:MM' };
  }
  if (b.blockedPackages !== undefined && !Array.isArray(b.blockedPackages)) {
    return { ok: false, error: 'قائمة التطبيقات غير صالحة' };
  }
  const blocked = b.blockedPackages ?? [];
  if (blocked.length > 100 || blocked.some(x =>
    typeof x !== 'string' || x.length === 0 || x.length > 200 || x.trim() !== x
  )) {
    return { ok: false, error: 'قائمة التطبيقات غير صالحة' };
  }
  return { ok: true, value: { dailyLimitMinutes: limit,
    quietStart: b.quietStart ?? null, quietEnd: b.quietEnd ?? null,
    blockedPackages: blocked } };
}
