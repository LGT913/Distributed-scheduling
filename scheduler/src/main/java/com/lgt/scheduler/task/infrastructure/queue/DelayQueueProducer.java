package com.lgt.scheduler.task.infrastructure.queue;

import com.lgt.scheduler.common.RedisKeys;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 延迟队列写入端，成员为 taskId、分数为到期 epoch 毫秒，重复写入只更新分数。
 *
 * @author lgt
 */
@Component
@RequiredArgsConstructor
public class DelayQueueProducer {

    private final StringRedisTemplate stringRedisTemplate;

    public void schedule(Long taskId, LocalDateTime executeAt) {
        long epochMillis = executeAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        stringRedisTemplate.opsForZSet()
                .add(RedisKeys.DELAY_TASK_ZSET, String.valueOf(taskId), epochMillis);
    }
}