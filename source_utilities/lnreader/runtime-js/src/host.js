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

export const getCurrentCall = () => currentCall;

export const enqueue = (call, run) => jobs.push({ call, run });

// Each event is turned into JSON on its own, so one that cannot be does not take the others with it.
const emit = event => events.push(JSON.stringify(event));

export function takeEvents() {
  while (nextJob < jobs.length) {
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
  const taken = events;
  events = [];
  return `[${taken.join()}]`;
}

/** Queues work for Kotlin. `done` gets its result, or `{ error }` when the call ends first. */
export function ask(event, done) {
  const call = currentCall;
  if (!activeCalls.has(call)) {
    done({ error: 'No plugin call is running' });
    return 0;
  }
  const id = nextEventId++;
  pending.set(id, { call, done });
  emit({ ...event, id, call });
  return id;
}

export function settle(id, resultJson) {
  const entry = pending.get(id);
  if (!entry) return;
  pending.delete(id);
  currentCall = entry.call;
  entry.done(JSON.parse(resultJson));
}

/** Drops queued work without calling back. */
export function abort(id) {
  if (pending.delete(id)) emit({ type: 'abort', id });
}

export function beginCall(call) {
  activeCalls.add(call);
  currentCall = call;
}

export function endCall(call) {
  activeCalls.delete(call);
  // Another call may be waiting on a promise this one started, so its requests must fail, not vanish.
  for (const [id, entry] of [...pending]) {
    if (entry.call === call) settle(id, '{"error":"The plugin call has ended"}');
  }
}

export const settleCall = (call, result) => emit({ type: 'settled', call, ...result });

export const store = (key, value) => emit({ type: 'store', key, value });

const describe = value => {
  if (typeof value === 'string') return value;
  if (value instanceof Error) return `${value}\n${value.stack || ''}`.trim();
  try {
    return JSON.stringify(value) || String(value);
  } catch (e) {
    return String(value);
  }
};

const log = level => (...args) => emit({ type: 'log', level, message: args.map(describe).join(' ') });

globalThis.console = {
  log: log('info'),
  info: log('info'),
  debug: log('debug'),
  trace: log('debug'),
  warn: log('warn'),
  error: log('error'),
};
