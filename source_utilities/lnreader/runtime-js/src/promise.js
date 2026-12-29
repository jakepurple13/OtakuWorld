// Zipline never runs native promise callbacks, so this replaces Promise with one that uses our own queue.
import { enqueue, getCurrentCall, handled, rejected } from './host.js';

const PENDING = 0;
const FULFILLED = 1;
const REJECTED = 2;

const isObject = value => (typeof value === 'object' && value !== null) || typeof value === 'function';

class LnPromise {
  constructor(executor) {
    if (typeof executor !== 'function') throw new TypeError('Promise resolver is not a function');
    this._state = PENDING;
    this._value = undefined;
    this._reactions = [];
    const { resolve, reject } = resolvers(this);
    try {
      executor(resolve, reject);
    } catch (e) {
      reject(e);
    }
  }

  then(onFulfilled, onRejected) {
    const call = getCurrentCall();
    handled(this);
    return new this.constructor((resolve, reject) => {
      const react = () => enqueue(call, () => {
        const handler = this._state === FULFILLED ? onFulfilled : onRejected;
        if (typeof handler !== 'function') {
          (this._state === FULFILLED ? resolve : reject)(this._value);
          return;
        }
        try {
          resolve(handler(this._value));
        } catch (e) {
          reject(e);
        }
      });
      if (this._state === PENDING) this._reactions.push(react);
      else react();
    });
  }

  catch(onRejected) {
    return this.then(undefined, onRejected);
  }

  finally(onFinally) {
    if (typeof onFinally !== 'function') return this.then(onFinally, onFinally);
    const run = () => this.constructor.resolve(onFinally());
    return this.then(
      value => run().then(() => value),
      error => run().then(() => {
        throw error;
      }),
    );
  }

  static resolve(value) {
    return value instanceof this && value.constructor === this ? value : new this(resolve => resolve(value));
  }

  static reject(error) {
    return new this((_, reject) => reject(error));
  }

  static all(values) {
    return collect(this, values, (promise, set, reject) => promise.then(set, reject));
  }

  static allSettled(values) {
    return collect(this, values, (promise, set) => promise.then(
      value => set({ status: 'fulfilled', value }),
      reason => set({ status: 'rejected', reason }),
    ));
  }

  static any(values) {
    return new this((resolve, reject) => {
      collect(this, values, (promise, set) => promise.then(resolve, set)).then(errors => {
        const error = new Error('All promises were rejected');
        error.name = 'AggregateError';
        error.errors = errors;
        reject(error);
      }, reject);
    });
  }

  static race(values) {
    return new this((resolve, reject) => {
      for (const value of values) this.resolve(value).then(resolve, reject);
    });
  }

  get [Symbol.toStringTag]() {
    return 'Promise';
  }
}

function settle(promise, state, value) {
  promise._state = state;
  promise._value = value;
  const reactions = promise._reactions;
  promise._reactions = [];
  if (state === REJECTED && !reactions.length) rejected(promise);
  reactions.forEach(react => react());
}

/** One resolve/reject pair, of which only the first call counts. */
function resolvers(promise) {
  let called = false;
  const reject = error => {
    if (called) return;
    called = true;
    settle(promise, REJECTED, error);
  };
  const resolve = value => {
    if (called) return;
    called = true;
    let then;
    try {
      if (value === promise) throw new TypeError('A promise cannot resolve to itself');
      then = isObject(value) ? value.then : undefined;
    } catch (e) {
      settle(promise, REJECTED, e);
      return;
    }
    if (typeof then !== 'function') {
      settle(promise, FULFILLED, value);
      return;
    }
    enqueue(getCurrentCall(), () => {
      const next = resolvers(promise);
      try {
        then.call(value, next.resolve, next.reject);
      } catch (e) {
        next.reject(e);
      }
    });
  };
  return { resolve, reject };
}

/** Resolves to one result per value, in order, once `watch` has set them all. */
function collect(constructor, values, watch) {
  return new constructor((resolve, reject) => {
    const results = [];
    let left = 1;
    const finishOne = () => {
      if (--left === 0) resolve(results);
    };
    let index = 0;
    for (const value of values) {
      const at = index++;
      results[at] = undefined;
      left++;
      watch(constructor.resolve(value), result => {
        results[at] = result;
        finishOne();
      }, reject);
    }
    finishOne();
  });
}

globalThis.Promise = LnPromise;
