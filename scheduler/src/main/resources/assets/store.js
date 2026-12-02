/**
 * 页面状态：快照、趋势缓存、任务分页。所有写入集中在此，组件只读。
 */
const AppStore = (() => {
    const MAX_TREND_POINTS = 60;

    const state = Vue.reactive({
        token: ApiClient.getToken(),
        connection: 'idle',
        connectionHint: '',
        snapshot: null,
        snapshotAt: 0,
        trend: [],
        tasks: [],
        taskTotal: 0,
        taskPage: 1,
        taskSize: 20,
        taskLoading: false,
        taskError: '',
        actionMessage: '',
        actionError: ''
    });

    function setConnection(status, hint) {
        state.connection = status;
        state.connectionHint = hint || '';
    }

    function numberOrNull(value) {
        return typeof value === 'number' ? value : null;
    }

    /**
     * 应用一帧快照。时间戳不递增的帧直接丢弃，防止乱序导致趋势回退。
     */
    function applySnapshot(snapshot) {
        if (!snapshot || typeof snapshot.timestamp !== 'number') {
            return;
        }
        if (state.snapshot && snapshot.timestamp <= state.snapshot.timestamp) {
            return;
        }
        state.snapshot = snapshot;
        state.snapshotAt = snapshot.timestamp;

        const executor = snapshot.executor || {};
        state.trend.push({
            time: snapshot.timestamp,
            streamPending: numberOrNull(snapshot.streamPending),
            outboxPending: numberOrNull(snapshot.outboxPending),
            queueSize: numberOrNull(executor.queueSize)
        });
        if (state.trend.length > MAX_TREND_POINTS) {
            state.trend.splice(0, state.trend.length - MAX_TREND_POINTS);
        }
    }

    async function loadTasks(page, size) {
        state.taskLoading = true;
        state.taskError = '';
        try {
            const data = await ApiClient.tasks(page || state.taskPage, size || state.taskSize);
            state.tasks = (data && data.records) || [];
            state.taskTotal = (data && data.total) || 0;
            state.taskPage = (data && data.current) || page || 1;
            state.taskSize = (data && data.size) || size || 20;
        } catch (e) {
            state.taskError = e.message;
            state.tasks = [];
            state.taskTotal = 0;
        } finally {
            state.taskLoading = false;
        }
    }

    async function cancelTask(id) {
        state.actionMessage = '';
        state.actionError = '';
        try {
            await ApiClient.cancelTask(id);
            state.actionMessage = '任务 ' + id + ' 已提交取消';
            await loadTasks(state.taskPage, state.taskSize);
        } catch (e) {
            state.actionError = '取消失败：' + e.message;
        }
    }

    function reset() {
        state.snapshot = null;
        state.snapshotAt = 0;
        state.trend.splice(0, state.trend.length);
        state.tasks = [];
        state.taskTotal = 0;
        state.taskLoading = false;
        state.taskError = '';
        state.actionMessage = '';
        state.actionError = '';
    }

    return {
        state: state,
        MAX_TREND_POINTS: MAX_TREND_POINTS,
        setConnection: setConnection,
        applySnapshot: applySnapshot,
        loadTasks: loadTasks,
        cancelTask: cancelTask,
        reset: reset
    };
})();