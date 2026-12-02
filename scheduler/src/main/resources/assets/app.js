/**
 * 监控面板应用。组件全部使用字符串模板，避免在 DOM 模板中使用组件属性。
 */
(function () {
    const { createApp, ref, computed, onMounted, onBeforeUnmount, watch } = Vue;

    const STATUS_LABELS = {
        QUEUED: '排队中',
        RUNNING: '运行中',
        RETRY_WAIT: '等待重试',
        SUCCESS: '成功',
        FAILED: '失败',
        CANCELLED: '已取消'
    };

    const STATUS_COLORS = {
        QUEUED: '#64748b',
        RUNNING: '#2563eb',
        RETRY_WAIT: '#d97706',
        SUCCESS: '#16a34a',
        FAILED: '#dc2626',
        CANCELLED: '#94a3b8'
    };

    const CONNECTION_LABELS = {
        idle: '未连接',
        connecting: '连接中',
        open: '已连接',
        reconnecting: '重连中',
        unauthorized: '认证失效',
        error: '连接异常'
    };

    const CANCELABLE = ['QUEUED', 'RUNNING', 'RETRY_WAIT'];

    function pad(value) {
        return String(value).padStart(2, '0');
    }

    function formatTime(millis) {
        if (!millis) {
            return '—';
        }
        const date = new Date(millis);
        return pad(date.getHours()) + ':' + pad(date.getMinutes()) + ':' + pad(date.getSeconds());
    }

    function formatDateTime(text) {
        if (!text) {
            return '—';
        }
        const date = new Date(text);
        if (isNaN(date.getTime())) {
            return String(text);
        }
        return pad(date.getMonth() + 1) + '-' + pad(date.getDate()) + ' '
            + pad(date.getHours()) + ':' + pad(date.getMinutes()) + ':' + pad(date.getSeconds());
    }

    /** 数值缺失显示「暂不可用」，不得回退为 0。 */
    function formatNumber(value) {
        return typeof value === 'number' ? value : '暂不可用';
    }

    function truncateUrl(url) {
        if (!url) {
            return '—';
        }
        return url.length > 64 ? url.slice(0, 61) + '…' : url;
    }

    function shortId(id) {
        const text = id === undefined || id === null ? '' : String(id);
        return text.length > 8 ? '…' + text.slice(-8) : text;
    }

    const StatusChart = {
        props: {
            statusCounts: { type: Object, default: () => ({}) }
        },
        setup(props) {
            const el = ref(null);
            let chart = null;
            let observer = null;

            function buildOption() {
                const data = Object.keys(STATUS_LABELS)
                    .map((key) => ({
                        name: STATUS_LABELS[key],
                        value: props.statusCounts[key] || 0,
                        itemStyle: { color: STATUS_COLORS[key] }
                    }))
                    .filter((item) => item.value > 0);

                if (data.length === 0) {
                    return {
                        title: {
                            text: '暂无任务数据',
                            left: 'center',
                            top: 'middle',
                            textStyle: { color: '#94a3b8', fontSize: 13, fontWeight: 'normal' }
                        }
                    };
                }

                return {
                    tooltip: { trigger: 'item', formatter: '{b}：{c}（{d}%）' },
                    legend: {
                        bottom: 0,
                        icon: 'circle',
                        itemWidth: 8,
                        itemHeight: 8,
                        textStyle: { color: '#5b6472', fontSize: 12 }
                    },
                    series: [{
                        type: 'pie',
                        radius: ['46%', '68%'],
                        center: ['50%', '44%'],
                        avoidLabelOverlap: true,
                        label: { formatter: '{b} {c}', color: '#3d4653', fontSize: 11 },
                        labelLine: { length: 8, length2: 8 },
                        data: data
                    }]
                };
            }

            function render() {
                if (!el.value) {
                    return;
                }
                if (typeof echarts === 'undefined') {
                    return;
                }
                if (!chart) {
                    chart = echarts.init(el.value);
                }
                chart.setOption(buildOption(), true);
            }

            onMounted(() => {
                render();
                if (el.value && typeof ResizeObserver !== 'undefined') {
                    observer = new ResizeObserver(() => {
                        if (chart) {
                            chart.resize();
                        }
                    });
                    observer.observe(el.value);
                }
            });

            watch(() => props.statusCounts, render, { deep: true });

            onBeforeUnmount(() => {
                if (observer) {
                    observer.disconnect();
                    observer = null;
                }
                if (chart) {
                    chart.dispose();
                    chart = null;
                }
            });

            return { el: el };
        },
        template: '<div class="chart" ref="el"></div>'
    };

    const TrendChart = {
        props: {
            trend: { type: Array, default: () => [] }
        },
        setup(props) {
            const el = ref(null);
            let chart = null;
            let observer = null;

            function pick(points, key) {
                return points.map((point) => (typeof point[key] === 'number' ? point[key] : null));
            }

            function buildOption() {
                const points = props.trend || [];
                if (points.length === 0) {
                    return {
                        title: {
                            text: '等待采样数据',
                            left: 'center',
                            top: 'middle',
                            textStyle: { color: '#94a3b8', fontSize: 13, fontWeight: 'normal' }
                        }
                    };
                }

                const labels = points.map((point) => formatTime(point.time));
                const lineBase = { type: 'line', smooth: true, showSymbol: false, connectNulls: false };

                return {
                    tooltip: { trigger: 'axis' },
                    legend: {
                        top: 0,
                        icon: 'roundRect',
                        itemWidth: 10,
                        itemHeight: 4,
                        textStyle: { color: '#5b6472', fontSize: 12 }
                    },
                    grid: { left: 44, right: 16, top: 34, bottom: 26 },
                    xAxis: {
                        type: 'category',
                        boundaryGap: false,
                        data: labels,
                        axisLine: { lineStyle: { color: '#e3e8ef' } },
                        axisLabel: { color: '#8a94a6', fontSize: 11 }
                    },
                    yAxis: {
                        type: 'value',
                        minInterval: 1,
                        splitLine: { lineStyle: { color: '#eef2f7' } },
                        axisLabel: { color: '#8a94a6', fontSize: 11 }
                    },
                    series: [
                        Object.assign({ name: 'Stream Pending', data: pick(points, 'streamPending'), itemStyle: { color: '#2563eb' } }, lineBase),
                        Object.assign({ name: 'Outbox Pending', data: pick(points, 'outboxPending'), itemStyle: { color: '#d97706' } }, lineBase),
                        Object.assign({ name: '线程池队列', data: pick(points, 'queueSize'), itemStyle: { color: '#16a34a' } }, lineBase)
                    ]
                };
            }

            function render() {
                if (!el.value || typeof echarts === 'undefined') {
                    return;
                }
                if (!chart) {
                    chart = echarts.init(el.value);
                }
                chart.setOption(buildOption(), true);
            }

            onMounted(() => {
                render();
                if (el.value && typeof ResizeObserver !== 'undefined') {
                    observer = new ResizeObserver(() => {
                        if (chart) {
                            chart.resize();
                        }
                    });
                    observer.observe(el.value);
                }
            });

            watch(() => props.trend.length, render);
            watch(() => props.trend, render, { deep: true });

            onBeforeUnmount(() => {
                if (observer) {
                    observer.disconnect();
                    observer = null;
                }
                if (chart) {
                    chart.dispose();
                    chart = null;
                }
            });

            return { el: el };
        },
        template: '<div class="chart" ref="el"></div>'
    };

    const TaskTable = {
        props: {
            tasks: { type: Array, default: () => [] },
            page: { type: Number, default: 1 },
            size: { type: Number, default: 20 },
            total: { type: Number, default: 0 },
            loading: { type: Boolean, default: false },
            error: { type: String, default: '' }
        },
        emits: ['refresh', 'page-change', 'cancel'],
        setup() {
            function statusLabel(status) {
                return STATUS_LABELS[status] || status || '—';
            }

            function canCancel(status) {
                return CANCELABLE.indexOf(status) >= 0;
            }

            function hasNext(page, size, total) {
                return page * size < total;
            }

            return {
                statusLabel: statusLabel,
                canCancel: canCancel,
                hasNext: hasNext,
                formatDateTime: formatDateTime,
                truncateUrl: truncateUrl,
                shortId: shortId
            };
        },
        template: `
      <section class="panel">
        <div class="panel-head">
          <h3>最近任务</h3>
          <div class="panel-actions">
            <span class="muted small" v-if="total">共 {{ total }} 条</span>
            <button class="btn btn-ghost" type="button" :disabled="loading" @click="$emit('refresh')">刷新</button>
          </div>
        </div>
        <p class="alert alert-error" v-if="error">{{ error }}</p>
        <p class="muted" v-if="loading">加载中…</p>
        <div class="table-wrap" v-else-if="tasks.length">
          <table class="table">
            <thead>
              <tr>
                <th>任务 ID</th>
                <th>URL</th>
                <th>域名</th>
                <th>状态</th>
                <th>尝试</th>
                <th>创建时间</th>
                <th>更新时间</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="task in tasks" :key="task.id">
                <td class="mono">{{ shortId(task.id) }}</td>
                <td class="url" :title="task.canonicalUrl">{{ truncateUrl(task.canonicalUrl) }}</td>
                <td>{{ task.domain || '—' }}</td>
                <td>
                  <span class="status" :class="'status-' + task.status">{{ statusLabel(task.status) }}</span>
                </td>
                <td>{{ task.attemptCount }} / {{ task.maxAttempts }}</td>
                <td>{{ formatDateTime(task.createdAt) }}</td>
                <td>{{ formatDateTime(task.updatedAt) }}</td>
                <td>
                  <button class="btn btn-danger btn-sm" type="button"
                          :disabled="!canCancel(task.status)"
                          @click="$emit('cancel', task)">取消</button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p class="muted" v-else>暂无任务数据</p>
        <div class="pager">
          <button class="btn btn-ghost" type="button" :disabled="page <= 1" @click="$emit('page-change', page - 1)">上一页</button>
          <span class="muted small">第 {{ page }} 页 · 每页 {{ size }} 条</span>
          <button class="btn btn-ghost" type="button" :disabled="!hasNext(page, size, total)" @click="$emit('page-change', page + 1)">下一页</button>
        </div>
      </section>
    `
    };

    const App = {
        components: {
            StatusChart: StatusChart,
            TrendChart: TrendChart,
            TaskTable: TaskTable
        },
        setup() {
            const state = AppStore.state;
            const tokenInput = ref('');
            const authError = ref('');

            const connectionLabel = computed(() => CONNECTION_LABELS[state.connection] || state.connection);
            const lastUpdate = computed(() => (state.snapshotAt ? formatTime(state.snapshotAt) : '—'));
            const instanceId = computed(() => (state.snapshot && state.snapshot.instanceId) || '');
            const statusCounts = computed(() => (state.snapshot && state.snapshot.taskStatus) || {});

            const kpiItems = computed(() => {
                const snapshot = state.snapshot;
                const counts = (snapshot && snapshot.taskStatus) || {};
                const executor = (snapshot && snapshot.executor) || {};
                const items = Object.keys(STATUS_LABELS).map((key) => ({
                    key: key,
                    label: STATUS_LABELS[key],
                    value: counts[key] === undefined ? '—' : counts[key]
                }));
                items.push({ key: 'stream', label: 'Stream Pending', value: formatNumber(snapshot ? snapshot.streamPending : null) });
                items.push({ key: 'outbox', label: 'Outbox Pending', value: formatNumber(snapshot ? snapshot.outboxPending : null) });
                items.push({ key: 'rateLimited', label: '限流次数', value: formatNumber(snapshot ? snapshot.rateLimited : null) });
                items.push({ key: 'connections', label: '监控连接', value: formatNumber(snapshot ? snapshot.connections : null) });
                items.push({ key: 'queue', label: '线程池队列', value: formatNumber(executor.queueSize) });
                return items;
            });

            const executorRows = computed(() => {
                const executor = (state.snapshot && state.snapshot.executor) || {};
                return [
                    { label: '核心线程数', value: formatNumber(executor.corePoolSize) },
                    { label: '最大线程数', value: formatNumber(executor.maxPoolSize) },
                    { label: '当前线程数', value: formatNumber(executor.poolSize) },
                    { label: '活跃线程数', value: formatNumber(executor.activeCount) },
                    { label: '队列长度', value: formatNumber(executor.queueSize) },
                    { label: '拒绝次数', value: formatNumber(executor.rejectedCount) }
                ];
            });

            function startMonitor() {
                AppStore.setConnection('connecting');
                MonitorSocket.start({
                    onState: (status, hint) => AppStore.setConnection(status, hint),
                    onMessage: (payload) => AppStore.applySnapshot(payload),
                    onAuthError: () => {
                        MonitorSocket.stop();
                        ApiClient.clearToken();
                        state.token = '';
                        state.connection = 'unauthorized';
                        authError.value = '管理令牌已失效，请重新输入';
                        AppStore.reset();
                    }
                });
                AppStore.loadTasks(1, state.taskSize);
            }

            function saveToken() {
                const value = (tokenInput.value || '').trim();
                if (value.length < 24) {
                    authError.value = '令牌长度不足，至少 24 位';
                    return;
                }
                ApiClient.setToken(value);
                state.token = value;
                tokenInput.value = '';
                authError.value = '';
                AppStore.reset();
                startMonitor();
            }

            function signOut() {
                MonitorSocket.stop();
                ApiClient.clearToken();
                state.token = '';
                AppStore.reset();
                AppStore.setConnection('idle');
                authError.value = '';
            }

            function refreshTasks() {
                AppStore.loadTasks(state.taskPage, state.taskSize);
            }

            function onPageChange(page) {
                AppStore.loadTasks(page, state.taskSize);
            }

            function onCancel(task) {
                const id = String(task.id);
                if (!window.confirm('确认取消任务 ' + id + ' ？')) {
                    return;
                }
                AppStore.cancelTask(id);
            }

            onMounted(() => {
                if (state.token) {
                    startMonitor();
                }
            });

            onBeforeUnmount(() => {
                MonitorSocket.stop();
            });

            return {
                state: state,
                tokenInput: tokenInput,
                authError: authError,
                connectionLabel: connectionLabel,
                lastUpdate: lastUpdate,
                instanceId: instanceId,
                statusCounts: statusCounts,
                kpiItems: kpiItems,
                executorRows: executorRows,
                maxTrend: AppStore.MAX_TREND_POINTS,
                saveToken: saveToken,
                signOut: signOut,
                refreshTasks: refreshTasks,
                onPageChange: onPageChange,
                onCancel: onCancel
            };
        },
        template: `
      <div class="page">
        <header class="topbar">
          <div class="brand">
            <span class="brand-name">任务调度监控</span>
            <span class="brand-sub">Day4 单实例演示</span>
          </div>
          <div class="topbar-right">
            <span class="conn" :class="'conn-' + state.connection">{{ connectionLabel }}</span>
            <span class="muted small">更新 {{ lastUpdate }}</span>
            <span class="muted small" v-if="instanceId">实例 {{ instanceId }}</span>
            <button class="btn btn-ghost" type="button" v-if="state.token" @click="signOut">退出</button>
          </div>
        </header>

        <section v-if="!state.token" class="panel auth-panel">
          <h2>管理员认证</h2>
          <p class="muted small">
            输入管理令牌（请求头 X-Admin-Token）。令牌只保存在当前标签页会话中，关闭标签页即失效。
          </p>
          <form class="auth-form" @submit.prevent="saveToken">
            <input class="input" type="password" v-model="tokenInput"
                   placeholder="请输入管理令牌（至少 24 位）" autocomplete="off">
            <p class="error" v-if="authError">{{ authError }}</p>
            <button class="btn btn-primary" type="submit">进入监控面板</button>
          </form>
        </section>

        <template v-else>
          <p class="alert alert-error" v-if="state.connection === 'unauthorized'">管理令牌已失效，请重新认证。</p>
          <p class="alert alert-warn" v-if="state.connection === 'reconnecting'">
            实时连接已断开，{{ state.connectionHint }}；当前展示的是上次采样数据。
          </p>
          <p class="alert alert-warn" v-if="state.connection === 'error'">{{ state.connectionHint }}</p>

          <section class="kpi-grid">
            <article class="kpi" v-for="item in kpiItems" :key="item.key">
              <span class="kpi-label">{{ item.label }}</span>
              <span class="kpi-value" :class="{ 'kpi-unknown': item.value === '暂不可用' }">{{ item.value }}</span>
            </article>
          </section>

          <section class="grid-2">
            <div class="panel">
              <div class="panel-head">
                <h3>任务状态分布</h3>
                <span class="muted small">当前时点</span>
              </div>
              <status-chart :status-counts="statusCounts"></status-chart>
            </div>
            <div class="panel">
              <div class="panel-head">
                <h3>积压趋势</h3>
                <span class="muted small">最近 {{ state.trend.length }} / {{ maxTrend }} 个采样点</span>
              </div>
              <trend-chart :trend="state.trend"></trend-chart>
            </div>
          </section>

          <section class="panel">
            <div class="panel-head">
              <h3>线程池与运行态</h3>
            </div>
            <div class="kv-grid">
              <div class="kv" v-for="row in executorRows" :key="row.label">
                <span class="kv-label">{{ row.label }}</span>
                <span class="kv-value">{{ row.value }}</span>
              </div>
            </div>
            <p class="muted small">线程池动态调参接口尚未提供，本区域只读展示。</p>
          </section>

          <p class="alert alert-ok" v-if="state.actionMessage">{{ state.actionMessage }}</p>
          <p class="alert alert-error" v-if="state.actionError">{{ state.actionError }}</p>

          <task-table
            :tasks="state.tasks"
            :page="state.taskPage"
            :size="state.taskSize"
            :total="state.taskTotal"
            :loading="state.taskLoading"
            :error="state.taskError"
            @refresh="refreshTasks"
            @page-change="onPageChange"
            @cancel="onCancel"></task-table>
        </template>
      </div>
    `
    };

    createApp(App).mount('#app');
})();