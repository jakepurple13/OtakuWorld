// QuickJS only parses ISO dates and its own toString format. Plugins also pass the written forms that sites show.
const MONTHS = [
  'january', 'february', 'march', 'april', 'may', 'june',
  'july', 'august', 'september', 'october', 'november', 'december',
];

const time = (zone = '') => `(?:\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?(?:\\s*([ap]m))?${zone})?`;
const MONTH_FIRST = new RegExp(`^([a-z]+)\\s+(\\d{1,2}),\\s*(\\d{4})${time()}$`, 'i');
const DAY_FIRST = new RegExp(`^(?:[a-z]{3},\\s*)?(\\d{1,2})\\s+([a-z]+)\\s+(\\d{4})${time('(?:\\s+(GMT|UTC?|[+-]\\d{4}))?')}$`, 'i');
const SLASHES_MONTH_FIRST = /^(\d{1,2})\/(\d{1,2})\/(\d{4})$/;
const SLASHES_YEAR_FIRST = /^(\d{4})\/(\d{1,2})\/(\d{1,2})$/;

const NativeDate = Date;
const parseNative = NativeDate.parse;

const monthOf = name => {
  const text = name.toLowerCase();
  return MONTHS.findIndex(month => month === text || month.slice(0, 3) === text);
};

function toTime(year, month, day, hourText = '0', minute = '0', second = '0', half, zone) {
  let hour = +hourText;
  if (half) {
    if (hour < 1 || hour > 12) return NaN;
    hour = (hour % 12) + (half.toLowerCase() === 'pm' ? 12 : 0);
  }
  if (hour > 23 || minute > 59 || second > 59) return NaN;
  // Rolls over when there is no such month or day.
  const date = new NativeDate(NativeDate.UTC(year, month, day));
  if (date.getUTCMonth() !== month || date.getUTCDate() !== +day) return NaN;
  if (!zone) return new NativeDate(+year, month, +day, hour, +minute, +second).getTime();
  const offset = /\d/.test(zone) ? (zone[0] === '-' ? -1 : 1) * (zone.slice(1, 3) * 60 + +zone.slice(3)) : 0;
  return NativeDate.UTC(year, month, day, hour, minute, second) - offset * 60000;
}

function parseWritten(text) {
  let match = MONTH_FIRST.exec(text);
  if (match) return toTime(match[3], monthOf(match[1]), match[2], ...match.slice(4));
  match = DAY_FIRST.exec(text);
  if (match) return toTime(match[3], monthOf(match[2]), match[1], ...match.slice(4));
  match = SLASHES_MONTH_FIRST.exec(text);
  if (match) return toTime(match[3], match[1] - 1, match[2]);
  match = SLASHES_YEAR_FIRST.exec(text);
  return match ? toTime(match[1], match[2] - 1, match[3]) : NaN;
}

NativeDate.parse = text => {
  const time = parseNative(text);
  return Number.isNaN(time) ? parseWritten(String(text).trim()) : time;
};

globalThis.Date = new Proxy(NativeDate, {
  construct: (target, args, newTarget) => Reflect.construct(
    target,
    args.length === 1 && typeof args[0] === 'string' ? [NativeDate.parse(args[0])] : args,
    newTarget,
  ),
});
NativeDate.prototype.constructor = globalThis.Date;
