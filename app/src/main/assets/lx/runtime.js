/*
 * 单个音源脚本的运行环境。运行在独立 iframe 里，每个脚本一份自己的 globalThis.lx，
 * 避免多个脚本在同一全局作用域里重复声明 const（feichangdao 会撞 EVENT_NAMES）。
 */
(function (global) {
  var reg = { handlers: {}, inited: null };

  function inFrame() {
    try { return global.parent && global.parent !== global; } catch (e) { return false; }
  }

  function post(channel, obj) {
    obj = obj || {};
    // 同源 iframe 里直接调父页面的函数，比 postMessage 在 file:// 下更可靠。
    try {
      if (inFrame() && typeof global.parent.__lxFromFrame === 'function') {
        global.parent.__lxFromFrame(channel, obj);
        return;
      }
    } catch (e) {}
    if (inFrame()) {
      try { global.parent.postMessage({ __lx: channel, payload: obj }, '*'); return; } catch (e) {}
    }
    try { Native.post(channel, JSON.stringify(obj)); } catch (e) {}
  }

  function bridge() {
    try {
      if (global.parent && global.parent.Native) return global.parent.Native;
    } catch (e) {}
    try {
      if (global.top && global.top.Native) return global.top.Native;
    } catch (e) {}
    try { return global.Native || null; } catch (e) { return null; }
  }

  global.lxInit = function (id) {
    var lx = {
      EVENT_NAMES: { request: 'request', inited: 'inited', updateAlert: 'updateAlert' },
      env: 'mobile',
      version: '2.0.0',
      currentScriptInfo: { name: id, description: '', version: '0.0.0' },
      on: function (name, handler) {
        reg.handlers[name] = handler;
      },
      send: function (name, data) {
        if (name === 'inited') reg.inited = data;
        if (name === 'inited' || name === 'updateAlert') {
          post('send', { id: id, name: name, data: data });
        }
      },
      request: function (url, options, callback) {
        options = options || {};
        var method = (options.method || 'GET').toUpperCase();
        var headers = options.headers || {};
        var body = options.body;
        if (body && typeof body !== 'string') {
          try { body = JSON.stringify(body); } catch (e) { body = String(body); }
        }
        var res;
        try {
          var api = bridge();
          if (!api) throw new Error('native bridge missing');
          res = JSON.parse(api.httpRequest(method, String(url), JSON.stringify(headers), body || ''));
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
      utils: { crypto: {}, buffer: {}, zlib: {} }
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

    if (!reg.handlers.request) { fail(new Error('脚本未就绪')); return; }

    var info;
    try { info = JSON.parse(infoJson); } catch (e) { info = {}; }
    timer = setTimeout(function () { fail(new Error('解析超时')); }, 25000);

    try {
      var ret = reg.handlers.request({
        source: platform,
        action: 'musicUrl',
        info: { type: quality, musicInfo: info }
      }, finish, function () {});
      if (ret && typeof ret.then === 'function') {
        ret.then(function (r) { if (r) finish(r); }).catch(fail);
      }
    } catch (e) {
      fail(e);
    }
  };
})(window);
