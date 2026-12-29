// The link to Kotlin. Zipline can only evaluate text, so everything the script needs from Kotlin is queued here
// as an event, and Kotlin hands the result back through settle().

const jobs = [];
let nextJob = 0;
let events = [];
let nextEventId = 1;
const pending = new Map();
const activeCalls = new Set();
// The plugin call that the running code belongs to, so that cancelling it cancels only its own requests.
let currentCall = 0;
// Promises that were rejected and that nothing handles, up to a limit so that they cannot fill the heap.
const unhandled = new Set();
const MAX_UNHANDLED = 100;
// How long work of an ended call waits before it fails, so that endless retries do not keep the thread busy.
const ENDED_PAUSE = 100;
// What one evaluation may hand to Kotlin. LnPluginContext checks the same limits, because a plugin can get around these.
const MAX_EVENTS = 10000;
const MAX_EVENTS_LENGTH = 20000000;
const MAX_LOGS = 500;
const MAX_LOG_LENGTH = 2000;
// Requests and timers that may be open at once.
const MAX_PENDING = 1000;
let eventsLength = 0;
let logs = 0;
// Set once a limit is passed. The evaluation then fails, and Kotlin drops the whole context.
let overflow = false;
const ENDED = { error: 'The plugin call has ended' };

export const getCurrentCall = () => currentCall;

export const enqueue = (call, run) => jobs.push({ call, run });

export const rejected = promise => {
  if (unhandled.size < MAX_UNHANDLED) unhandled.add(promise);
};

export const handled = promise => unhandled.delete(promise);

// Each event is turned into JSON on its own, so one that cannot be does not take the others with it.
const emit = event => {
  if (overflow) return;
  const text = JSON.stringify(event);
  eventsLength += text.length + 1;
  if (events.length >= MAX_EVENTS || eventsLength > MAX_EVENTS_LENGTH) overflow = true;
  else events.push(text);
};

export function takeEvents() {
  while (nextJob < jobs.length && !overflow) {
    const job = jobs[nextJob++];
    // Free finished jobs, or an endless promise chain fills the heap before the time limit stops it.
    if (nextJob === 1000) {
      jobs.splice(0, nextJob);
      nextJob = 0;
    }
    currentCall = job.call;
    job.run();
  }
  jobs.length = 0;
  nextJob = 0;
  currentCall = 0;
  unhandled.forEach(promise => console.warn('Unhandled promise rejection:', promise._value));
  unhandled.clear();
  if (logs > MAX_LOGS) emit({ type: 'log', level: 'warn', message: `${logs - MAX_LOGS} more messages were left out` });
  if (overflow) throw new Error('The plugin asked for too much at once');
  const taken = events;
  events = [];
  eventsLength = 0;
  logs = 0;
  return `[${taken.join()}]`;
}

/**
 * Gives an entry of `pending` to Kotlin, which does the work as part of a running call. When the call that asked for
 * it has ended, any other call can carry it, and without one it waits for the next call.
 */
function send(id, entry) {
  entry.carrier = activeCalls.has(entry.call) ? entry.call : [...activeCalls].pop();
  if (entry.carrier === undefined) return;
  const event = { ...entry.event, id, call: entry.carrier };
  if (event.type === 'timer') event.delay = Math.min(event.delay, Math.max(0, entry.due - Date.now()));
  emit(event);
}

/** Drops the oldest work of a call that has ended, since most likely nothing waits for it. */
function makeRoom() {
  for (const [id, entry] of pending) {
    if (!activeCalls.has(entry.call)) {
      abort(id);
      return;
    }
  }
  overflow = true;
}

/** Queues work for Kotlin. `done` gets its result, or `{ error }` when the call ends first; timers never fail. */
export function ask(event, done) {
  if (event.type !== 'timer' && !activeCalls.has(currentCall)) {
    return ask({ type: 'timer', delay: ENDED_PAUSE }, () => done(ENDED));
  }
  if (!overflow && pending.size >= MAX_PENDING) makeRoom();
  if (overflow) return 0;
  const id = nextEventId++;
  const entry = { call: currentCall, event, done, due: Date.now() + event.delay };
  pending.set(id, entry);
  send(id, entry);
  return id;
}

function finish(id, result) {
  const entry = pending.get(id);
  if (!entry) return;
  pending.delete(id);
  currentCall = entry.call;
  entry.done(result);
}

export const settle = (id, resultJson) => finish(id, JSON.parse(resultJson));

/** Drops queued work without calling back. */
export function abort(id) {
  if (pending.delete(id)) emit({ type: 'abort', id });
}

export function beginCall(call) {
  activeCalls.add(call);
  currentCall = call;
  for (const [id, entry] of pending) {
    if (entry.carrier === undefined) send(id, entry);
  }
}

export function endCall(call) {
  activeCalls.delete(call);
  // Another call may be waiting on a promise this one started, so its timers go on and its requests fail.
  for (const [id, entry] of [...pending]) {
    if (entry.carrier !== call) continue;
    if (entry.event.type === 'timer') send(id, entry);
    else finish(id, ENDED);
  }
}

export const settleCall = (call, result) => emit({ type: 'settled', call, ...result });

export const store = (key, value) => emit({ type: 'store', key, value });

const describe = value => {
  if (typeof value === 'string') return value;
  // Reading a value that a plugin made can throw.
  try {
    if (value instanceof Error) return `${value}\n${value.stack || ''}`.trim();
    return JSON.stringify(value) || String(value);
  } catch (e) {
    return '(unreadable value)';
  }
};

const log = level => (...args) => {
  if (++logs > MAX_LOGS) return;
  emit({ type: 'log', level, message: args.map(describe).join(' ').slice(0, MAX_LOG_LENGTH) });
};

globalThis.console = {
  log: log('info'),
  info: log('info'),
  debug: log('debug'),
  trace: log('debug'),
  warn: log('warn'),
  error: log('error'),
};
