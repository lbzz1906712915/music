/*
 * QuickJS 版 LX 运行环境（一个实例只跑一份脚本，天然隔离，不需要 iframe）。
 *
 * 与 WebView 版 assets/lx/runtime.js 的差别：
 *  - 没有 window：全局对象就是脚本里看到的 globalThis，lx 直接挂在上面；
 *  - 没有事件循环：setTimeout/setInterval 由 Kotlin 侧定期调 __lxTick() 驱动；
 *  - Native 是 Kotlin 侧挂上来的绑定（quickjs-kt），只暴露 post / httpRequest 两个方法；
 *  - 补了 lx.utils.buffer 与 lx.utils.crypto.md5（老运行环境里这三个是空对象，
 *    野花、草这类脚本一调就 TypeError）。
 */
(function (global) {
  var handlers = {};
  var inited = null;
  var timers = {};
  var timerSeq = 0;
  var timerCount = 0;

  function now() { return Date.now(); }

  function post(channel, obj) {
    try { Native.post(channel, JSON.stringify(obj || {})); } catch (e) {}
  }

  global.setTimeout = function (fn, ms) {
    var id = ++timerSeq;
    timers[id] = { fn: fn, at: now() + (ms || 0), every: 0 };
    timerCount++;
    return id;
  };
  global.setInterval = function (fn, ms) {
    var id = ++timerSeq;
    timers[id] = { fn: fn, at: now() + (ms || 1), every: ms || 1 };
    timerCount++;
    return id;
  };
  function clearTimer(id) {
    if (timers[id]) { delete timers[id]; timerCount--; }
  }
  global.clearTimeout = clearTimer;
  global.clearInterval = clearTimer;

  /** Kotlin 每几十毫秒调一次：跑到点的定时器，返回还剩几个（0 就可以停下泵）。 */
  global.__lxTick = function () {
    var t = now();
    for (var id in timers) {
      var item = timers[id];
      if (item.at > t) continue;
      if (item.every) item.at = t + item.every;
      else { delete timers[id]; timerCount--; }
      try { item.fn(); } catch (e) {}
    }
    return timerCount;
  };

  // ---------- 字节 / 编码 ----------
  var B64 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';

  function utf8Bytes(str) {
    str = String(str);
    var out = [];
    for (var i = 0; i < str.length; i++) {
      var c = str.charCodeAt(i);
      if (c < 0x80) out.push(c);
      else if (c < 0x800) out.push(0xc0 | (c >> 6), 0x80 | (c & 63));
      else if (c >= 0xd800 && c < 0xdc00 && i + 1 < str.length) {
        var c2 = str.charCodeAt(++i);
        var cp = 0x10000 + ((c - 0xd800) << 10) + (c2 - 0xdc00);
        out.push(0xf0 | (cp >> 18), 0x80 | ((cp >> 12) & 63), 0x80 | ((cp >> 6) & 63), 0x80 | (cp & 63));
      } else {
        out.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63));
      }
    }
    return out;
  }

  function utf8Str(bytes) {
    var out = '';
    for (var i = 0; i < bytes.length;) {
      var b = bytes[i++];
      if (b < 0x80) out += String.fromCharCode(b);
      else if (b < 0xe0) out += String.fromCharCode(((b & 31) << 6) | (bytes[i++] & 63));
      else if (b < 0xf0) {
        out += String.fromCharCode(((b & 15) << 12) | ((bytes[i++] & 63) << 6) | (bytes[i++] & 63));
      } else {
        var cp = ((b & 7) << 18) | ((bytes[i++] & 63) << 12) | ((bytes[i++] & 63) << 6) | (bytes[i++] & 63);
        cp -= 0x10000;
        out += String.fromCharCode(0xd800 + (cp >> 10), 0xdc00 + (cp & 1023));
      }
    }
    return out;
  }

  function b64Enc(bytes) {
    var out = '';
    for (var i = 0; i < bytes.length; i += 3) {
      var b0 = bytes[i], b1 = bytes[i + 1], b2 = bytes[i + 2];
      out += B64[b0 >> 2];
      out += B64[((b0 & 3) << 4) | ((b1 || 0) >> 4)];
      out += b1 === undefined ? '=' : B64[((b1 & 15) << 2) | ((b2 || 0) >> 6)];
      out += b2 === undefined ? '=' : B64[b2 & 63];
    }
    return out;
  }

  function b64Dec(str) {
    str = String(str).replace(/[^A-Za-z0-9+/=]/g, '');
    var out = [];
    for (var i = 0; i < str.length; i += 4) {
      var n0 = B64.indexOf(str[i]), n1 = B64.indexOf(str[i + 1]);
      var n2 = B64.indexOf(str[i + 2]), n3 = B64.indexOf(str[i + 3]);
      out.push((n0 << 2) | (n1 >> 4));
      if (n2 >= 0) out.push(((n1 & 15) << 4) | (n2 >> 2));
      if (n3 >= 0) out.push(((n2 & 3) << 6) | n3);
    }
    return out;
  }

  function hexEnc(bytes) {
    var out = '';
    for (var i = 0; i < bytes.length; i++) out += (bytes[i] < 16 ? '0' : '') + bytes[i].toString(16);
    return out;
  }

  function hexDec(str) {
    str = String(str).replace(/[^0-9a-fA-F]/g, '');
    var out = [];
    for (var i = 0; i + 1 < str.length; i += 2) out.push(parseInt(str.substr(i, 2), 16));
    return out;
  }

  function toBytes(input, enc) {
    if (input === undefined || input === null) return [];
    if (typeof input === 'string') {
      enc = (enc || 'utf8').toLowerCase();
      if (enc === 'base64') return b64Dec(input);
      if (enc === 'hex') return hexDec(input);
      if (enc === 'latin1' || enc === 'binary') {
        var raw = [];
        for (var i = 0; i < input.length; i++) raw.push(input.charCodeAt(i) & 255);
        return raw;
      }
      return utf8Bytes(input);
    }
    if (typeof input === 'number') {
      var zeros = [];
      for (var z = 0; z < input; z++) zeros.push(0);
      return zeros;
    }
    return Array.prototype.slice.call(input);
  }

  function bytesToStr(bytes, enc) {
    enc = (enc || 'utf8').toLowerCase();
    if (enc === 'hex') return hexEnc(bytes);
    if (enc === 'base64') return b64Enc(bytes);
    if (enc === 'latin1' || enc === 'binary') {
      var out = '';
      for (var i = 0; i < bytes.length; i++) out += String.fromCharCode(bytes[i]);
      return out;
    }
    return utf8Str(bytes);
  }

  var BufferProto = Object.create(Uint8Array.prototype);
  BufferProto.toString = function (enc) { return bytesToStr(this, enc || 'utf8'); };

  function makeBuffer(bytes) {
    var buf = new Uint8Array(bytes);
    try { Object.setPrototypeOf(buf, BufferProto); } catch (e) {}
    return buf;
  }

  var buffer = {
    from: function (input, enc) { return makeBuffer(toBytes(input, enc)); },
    bufToString: function (buf, enc) { return bytesToStr(buf, enc); },
    alloc: function (n) { return makeBuffer(toBytes(n)); },
  };
  if (!global.Buffer) global.Buffer = { from: buffer.from, alloc: buffer.alloc };

  // ---------- md5（不少音源的签名算法就是明文 md5） ----------
  function hexWord(n) {
    var s = '';
    for (var i = 0; i < 4; i++) {
      var b = (n >>> (8 * i)) & 255;
      s += (b < 16 ? '0' : '') + b.toString(16);
    }
    return s;
  }

  function md5(input) {
    var msg = toBytes(typeof input === 'string' ? input : input, 'utf8');
    var bits = msg.length * 8;
    msg.push(0x80);
    while (msg.length % 64 !== 56) msg.push(0);
    for (var i = 0; i < 8; i++) msg.push(Math.floor(bits / Math.pow(256, i)) & 255);

    var S = [
      7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
      5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
      4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
      6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21,
    ];
    var K = [];
    for (var k = 0; k < 64; k++) K[k] = Math.floor(Math.abs(Math.sin(k + 1)) * 4294967296);

    var a0 = 0x67452301, b0 = 0xefcdab89, c0 = 0x98badcfe, d0 = 0x10325476;
    for (var off = 0; off < msg.length; off += 64) {
      var M = [];
      for (var j = 0; j < 16; j++) {
        M[j] = msg[off + 4 * j] | (msg[off + 4 * j + 1] << 8) |
          (msg[off + 4 * j + 2] << 16) | (msg[off + 4 * j + 3] << 24);
      }
      var A = a0, B = b0, C = c0, D = d0;
      for (var i2 = 0; i2 < 64; i2++) {
        var F, g;
        if (i2 < 16) { F = (B & C) | (~B & D); g = i2; }
        else if (i2 < 32) { F = (D & B) | (~D & C); g = (5 * i2 + 1) % 16; }
        else if (i2 < 48) { F = B ^ C ^ D; g = (3 * i2 + 5) % 16; }
        else { F = C ^ (B | ~D); g = (7 * i2) % 16; }
        F = (F + A + K[i2] + M[g]) | 0;
        A = D; D = C; C = B;
        B = (B + ((F << S[i2]) | (F >>> (32 - S[i2])))) | 0;
      }
      a0 = (a0 + A) | 0; b0 = (b0 + B) | 0; c0 = (c0 + C) | 0; d0 = (d0 + D) | 0;
    }
    return hexWord(a0) + hexWord(b0) + hexWord(c0) + hexWord(d0);
  }

  var crypto = {
    md5: function (input) { return md5(input); },
    randomBytes: function (n) {
      var len = n || 16, out = [];
      for (var i = 0; i < len; i++) out.push(Math.floor(Math.random() * 256));
      return makeBuffer(out);
    },
  };

  if (!global.console) {
    var write = function (level) {
      return function () {
        var parts = [];
        for (var i = 0; i < arguments.length; i++) {
          var a = arguments[i];
          parts.push(typeof a === 'string' ? a : (function () { try { return JSON.stringify(a); } catch (e) { return String(a); } })());
        }
        post('log', { level: level, text: parts.join(' ') });
      };
    };
    global.console = { log: write('d'), info: write('i'), warn: write('w'), error: write('e') };
  }

  if (!global.TextDecoder) {
    global.TextDecoder = function (enc) { this.encoding = enc || 'utf-8'; };
    global.TextDecoder.prototype.decode = function (buf) { return bytesToStr(buf || [], 'utf8'); };
  }
  if (!global.TextEncoder) {
    global.TextEncoder = function () { this.encoding = 'utf-8'; };
    global.TextEncoder.prototype.encode = function (s) { return makeBuffer(utf8Bytes(s)); };
  }
  if (!global.atob) global.atob = function (s) { return bytesToStr(b64Dec(String(s)), 'latin1'); };
  if (!global.btoa) global.btoa = function (s) { return b64Enc(toBytes(String(s), 'latin1')); };

  // ---------- lx 本体：语义与 WebView 版 runtime.js 保持一致 ----------
  global.__lxInit = function (id) {
    var lx = {
      EVENT_NAMES: { request: 'request', inited: 'inited', updateAlert: 'updateAlert' },
      env: 'mobile',
      version: '2.0.0',
      currentScriptInfo: { name: id, description: '', version: '0.0.0' },
      on: function (name, handler) { handlers[name] = handler; },
      send: function (name, data) {
        if (name === 'inited') inited = data;
        if (name === 'inited' || name === 'updateAlert') {
          post('send', { id: id, name: name, data: data });
        }
      },
      request: function (url, options, callback) {
        options = options || {};
        var method = (options.method || 'GET').toUpperCase();
        var body = options.body;
        if (body && typeof body !== 'string') {
          try { body = JSON.stringify(body); } catch (e) { body = String(body); }
        }
        var res;
        try {
          res = JSON.parse(Native.httpRequest(method, String(url),
            JSON.stringify(options.headers || {}), body || ''));
        } catch (e) {
          res = { statusCode: 0, headers: {}, body: '', error: String(e) };
        }
        var promise = Promise.resolve(res);
        if (typeof callback === 'function') {
          setTimeout(function () {
            if (res.statusCode) callback(null, res, res.body);
            else callback(new Error(res.error || 'request failed'), null, null);
          }, 0);
        }
        return promise;
      },
      utils: { crypto: crypto, buffer: buffer, zlib: {} },
    };
    global.lx = lx;
    try { global.globalThis.lx = lx; } catch (e) {}
  };

  global.__lxResolve = function (reqId, platform, quality, infoJson) {
    var finished = false;
    var timer = null;

    function done(obj) {
      obj.reqId = reqId;
      post('resolve', obj);
    }
    function fail(e) {
      if (finished) return;
      finished = true;
      if (timer) clearTimeout(timer);
      done({ ok: false, error: String((e && e.message) || e) });
    }
    function finish(data) {
      if (finished) return;
      finished = true;
      if (timer) clearTimeout(timer);
      var url = null;
      var code = 200;
      var msg = '';
      if (typeof data === 'string') {
        url = data;
      } else if (data) {
        url = data.url || null;
        if (data.code !== undefined) code = data.code;
        msg = data.msg || data.message || '';
      }
      if (url) done({ ok: true, url: String(url), code: code });
      else fail(new Error(msg || ('code ' + code)));
    }

    if (!handlers.request) { fail(new Error('脚本未就绪')); return; }

    var info;
    try { info = JSON.parse(infoJson); } catch (e) { info = {}; }
    timer = setTimeout(function () { fail(new Error('解析超时')); }, 25000);

    try {
      var ret = handlers.request({
        source: platform,
        action: 'musicUrl',
        info: { type: quality, musicInfo: info },
      }, finish, function () {});
      if (ret && typeof ret.then === 'function') {
        ret.then(function (r) { if (r) finish(r); }).catch(fail);
      }
    } catch (e) {
      fail(e);
    }
  };
})(globalThis);
