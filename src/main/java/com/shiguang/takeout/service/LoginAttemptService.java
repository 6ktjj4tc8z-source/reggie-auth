package com.shiguang.takeout.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败次数限制（第二十次作业 · 改进二）
 *
 * 原来的问题：登录接口没有次数限制，攻击者可以无限次试密码（暴力破解）。
 *
 * 现在的规则：
 *   1. 同一账号在 5 分钟内连续登录失败 5 次 → 锁定 5 分钟
 *   2. 锁定期内即使密码正确也无法登录
 *   3. 登录成功后失败次数自动清零，不影响正常用户
 *
 * 为什么不用数据库存？失败计数是高频、临时性的状态，
 * 放内存最合适（重启即清空，也无伤大雅）；真实项目存 Redis 更佳。
 */
@Slf4j
@Service
public class LoginAttemptService {

    /** 允许的最大连续失败次数 */
    private static final int MAX_FAILS = 5;

    /** 失败计数窗口：5 分钟（在这个窗口内累计失败才算「连续」） */
    private static final long WINDOW_MS = 5 * 60 * 1000L;

    /** 锁定时长：5 分钟 */
    private static final long LOCK_MS = 5 * 60 * 1000L;

    /**
     * 一条失败记录：
     *   failCount   — 窗口内的失败次数
     *   windowStart — 窗口起点（第一次失败的时间）
     *   lockUntil   — 锁定截止时间（未锁定时为 0）
     */
    private record Attempt(int failCount, long windowStart, long lockUntil) {
    }

    /** 账号 -> 失败记录 */
    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

    /**
     * 登录前检查：账号是否处于锁定期
     *
     * @return 剩余锁定毫秒数；0 表示未锁定
     */
    public long lockedRemainMs(String username) {
        Attempt a = attempts.get(username);
        if (a == null || a.lockUntil() == 0) {
            return 0; // 没有失败记录，或有记录但未处于锁定期（lockUntil=0 是哨兵值）
        }
        long remain = a.lockUntil() - System.currentTimeMillis();
        if (remain <= 0) {
            attempts.remove(username); // 锁定已过期，自动解除
            return 0;
        }
        return remain;
    }

    /**
     * 记录一次登录失败
     *
     * 两种情况重新计数：第一次失败；或者上一次失败已经出了 5 分钟窗口。
     * 累计满 5 次立即锁定 5 分钟。
     */
    public void recordFail(String username) {
        long now = System.currentTimeMillis();
        attempts.compute(username, (k, a) -> {
            if (a == null || now - a.windowStart() > WINDOW_MS) {
                a = new Attempt(1, now, 0); // 新窗口，从这次开始计数
            } else {
                a = new Attempt(a.failCount() + 1, a.windowStart(), a.lockUntil());
            }
            if (a.failCount() >= MAX_FAILS) {
                a = new Attempt(0, now, now + LOCK_MS); // 满 5 次 → 锁定 5 分钟
            }
            return a;
        });
    }

    /**
     * 登录成功：失败次数自动清零
     *
     * 用户偶尔输错一两次是正常的，登录成功说明身份没问题，
     * 把计数清掉，避免之后被误伤。
     */
    public void clear(String username) {
        attempts.remove(username);
    }
}
