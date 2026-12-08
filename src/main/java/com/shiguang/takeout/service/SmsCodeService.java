package com.shiguang.takeout.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 短信验证码服务（第二十次作业 · 改进一）
 *
 * 原来的问题：验证码固定为 123456，并且直接随接口返回给前端。
 *   固定 → 可以被猜到；返回 → 任何拿到接口的人都能登录任意手机号。
 *
 * 现在的规则：
 *   1. 用 SecureRandom 生成 6 位随机数字（密码学安全的随机源，不可预测）
 *   2. 有效期 5 分钟，过期作废
 *   3. 只打印在后端控制台，绝不随接口返回
 *   4. 校验通过后立即作废，同一个验证码只能用一次
 *
 * 演示环境没有 Redis，先用 ConcurrentHashMap 代替验证码仓库；
 * 真实项目应存 Redis 并设置 5 分钟 TTL，逻辑完全一样。
 */
@Slf4j
@Service
public class SmsCodeService {

    /** 验证码有效期：5 分钟（毫秒） */
    private static final long EXPIRE_MS = 5 * 60 * 1000L;

    /** SecureRandom 比 Random 更安全：输出不可预测，适合生成验证码、令牌等安全场景 */
    private final SecureRandom random = new SecureRandom();

    /**
     * 一条验证码记录：验证码内容 + 过期时间戳
     */
    private record CodeEntry(String code, long expireAt) {
        boolean expired() {
            return System.currentTimeMillis() > expireAt;
        }
    }

    /** 验证码仓库：手机号 -> 验证码记录。同一手机号重复获取会覆盖旧码 */
    private final Map<String, CodeEntry> codeStore = new ConcurrentHashMap<>();

    /**
     * 生成并「发送」验证码
     *
     * 真实项目在生成之后应调用短信服务商接口把验证码发给用户；
     * 演示环境只打印在后端控制台，开发时去控制台里看验证码即可。
     */
    public void sendCode(String phone) {
        // ① 生成 6 位随机数字：%06d 保证不足 6 位时前面补 0
        String code = String.format("%06d", random.nextInt(1_000_000));

        // ② 存入仓库，5 分钟后过期
        codeStore.put(phone, new CodeEntry(code, System.currentTimeMillis() + EXPIRE_MS));

        // ③ 只打印在后端控制台 —— 绝不通过接口返回给前端
        log.info("[验证码] 手机号: {} 验证码: {} (5分钟内有效)", phone, code);

        // ④ 顺手清理已过期的验证码，防止 Map 无限膨胀
        codeStore.values().removeIf(CodeEntry::expired);
    }

    /**
     * 校验验证码
     *
     * 返回 true 的唯一路径：验证码存在、未过期、完全匹配。
     * 校验通过后立即从仓库删除 —— 同一个验证码只能用一次，
     * 即使被攻击者截获，第二次使用也会失败。
     */
    public boolean verify(String phone, String code) {
        CodeEntry entry = codeStore.get(phone);
        if (entry == null) {
            return false; // 没发送过，或已被使用作废
        }
        if (entry.expired()) {
            codeStore.remove(phone);
            return false; // 超过 5 分钟，过期作废
        }
        if (!entry.code().equals(code)) {
            return false; // 验证码不对（不删除，用户还有机会重输）
        }
        codeStore.remove(phone); // ★ 校验通过，立即作废
        return true;
    }
}
