/**
 * WebSocket 连接管理：每次连接前重新换取一次性 ticket，断开按指数退避重连。
 * 401 表示令牌失效，停止重连并交由页面处理。
 */
const MonitorSocket = (() => {
  const WS_PATH = '/ws/monitor';
  const BACKOFF_MS = [1000, 2000, 4000, 8000, 10000];

  let socket = null;
  let retryCount = 0;
  let retryTimer = null;
  let stopped = true;
  let handlers = {};

  function buildUrl(ticket) {
    const scheme = location.protocol === 'https:' ? 'wss://' : 'ws://';
    return scheme + location.host + WS_PATH + '?ticket=' + encodeURIComponent(ticket);
  }

  function notify(status, hint) {
    if (handlers.onState) {
      handlers.onState(status, hint);
    }
  }

  function scheduleRetry() {
    if (stopped) {
      return;
    }
    const delay = BACKOFF_MS[Math.min(retryCount, BACKOFF_MS.length - 1)];
    retryCount += 1;
    notify('reconnecting', Math.round(delay / 1000) + ' 秒后重试');
    retryTimer = setTimeout(connect, delay);
  }

  async function connect() {
    if (stopped) {
      return;
    }
    notify('connecting');

    let ticket;
    try {
      const data = await ApiClient.wsTicket();
      ticket = data && data.ticket;
    } catch (e) {
      if (e.status === 401) {
        notify('unauthorized');
        if (handlers.onAuthError) {
          handlers.onAuthError(e.message);
        }
        return;
      }
      notify('error', e.message);
      scheduleRetry();
      return;
    }

    if (!ticket) {
      notify('error', '票据签发失败');
      scheduleRetry();
      return;
    }

    try {
      socket = new WebSocket(buildUrl(ticket));
    } catch (e) {
      notify('error', 'WebSocket 创建失败');
      scheduleRetry();
      return;
    }

    socket.onopen = () => {
      retryCount = 0;
      notify('open');
    };

    socket.onmessage = (event) => {
      let payload;
      try {
        payload = JSON.parse(event.data);
      } catch (e) {
        return;
      }
      if (handlers.onMessage) {
        handlers.onMessage(payload);
      }
    };

    socket.onclose = (event) => {
      socket = null;
      if (stopped) {
        return;
      }
      if (event.code === 1013) {
        notify('error', '监控连接数已满，稍后重试');
      }
      scheduleRetry();
    };

    // onerror 之后必然触发 onclose，统一在 onclose 中处理重连
    socket.onerror = () => {};
  }

  return {
    start: function (callbacks) {
      handlers = callbacks || {};
      stopped = false;
      retryCount = 0;
      connect();
    },
    stop: function () {
      stopped = true;
      if (retryTimer) {
        clearTimeout(retryTimer);
        retryTimer = null;
      }
      if (socket) {
        socket.onclose = null;
        socket.onerror = null;
        socket.close();
        socket = null;
      }
    }
  };
})();
