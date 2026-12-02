/**
 * REST 封装：统一认证头、超时、ApiResponse 解包与错误转换。
 */
const ApiClient = (() => {
    const TOKEN_KEY = 'cs-admin-token';
    const TIMEOUT_MS = 15000;

    class ApiError extends Error {
        constructor(message, status, code) {
            super(message);
            this.name = 'ApiError';
            this.status = status;
            this.code = code;
        }
    }

    function getToken() {
        return sessionStorage.getItem(TOKEN_KEY) || '';
    }

    function setToken(value) {
        sessionStorage.setItem(TOKEN_KEY, value);
    }

    function clearToken() {
        sessionStorage.removeItem(TOKEN_KEY);
    }

    async function request(path, options) {
        const config = options || {};
        const headers = Object.assign({ Accept: 'application/json' }, config.headers || {});
        const token = getToken();
        if (token) {
            headers['X-Admin-Token'] = token;
        }
        if (config.body !== undefined) {
            headers['Content-Type'] = 'application/json';
        }

        const controller = new AbortController();
        const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);

        let response;
        try {
            response = await fetch(path, {
                method: config.method || 'GET',
                headers: headers,
                body: config.body,
                signal: controller.signal,
                credentials: 'same-origin'
            });
        } catch (e) {
            throw new ApiError(e.name === 'AbortError' ? '请求超时，请稍后重试' : '网络异常，无法连接服务', 0, -1);
        } finally {
            clearTimeout(timer);
        }

        let payload = null;
        try {
            payload = await response.json();
        } catch (e) {
            payload = null;
        }

        if (response.status === 401) {
            clearToken();
            throw new ApiError('管理令牌无效或已失效，请重新认证', 401, -1);
        }
        if (!response.ok) {
            const message = payload && payload.message ? payload.message : '请求失败（HTTP ' + response.status + '）';
            throw new ApiError(message, response.status, payload ? payload.code : -1);
        }
        if (!payload || payload.code !== 0) {
            throw new ApiError(payload && payload.message ? payload.message : '业务处理失败', response.status, payload ? payload.code : -1);
        }
        return payload.data;
    }

    return {
        ApiError: ApiError,
        getToken: getToken,
        setToken: setToken,
        clearToken: clearToken,
        snapshot: () => request('/api/monitor/snapshot'),
        wsTicket: () => request('/api/admin/ws-ticket', { method: 'POST' }),
        tasks: (page, size) => request('/api/tasks?page=' + encodeURIComponent(page) + '&size=' + encodeURIComponent(size)),
        cancelTask: (id) => request('/api/tasks/' + encodeURIComponent(id) + '/cancel', { method: 'POST' })
    };
})();