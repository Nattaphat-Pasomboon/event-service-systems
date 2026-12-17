package com.event.backend.modules.auth.service;

import com.event.backend.common.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * จำกัดการเดารหัสผ่าน นับความพยายามล็อกอินในหน้าต่าง 15 นาที เกินแล้วปฏิเสธทันทีจนหน้าต่างหมด
 * <ul>
 *   <li>รายอีเมลต่อที่อยู่ IP: 5 ครั้ง ไม่ใช้อีเมลอย่างเดียวเพื่อไม่ให้คนอื่นล็อกบัญชีเหยื่อได้จากที่อื่น</li>
 *   <li>รายที่อยู่ IP รวมทุกอีเมล: 20 ครั้ง กันการไล่เดาหลายอีเมลจากเครื่องเดียว</li>
 * </ul>
 * จองสิทธิ์ก่อนตรวจรหัสผ่านใน critical section เดียวกับการนับ คำขอที่มาพร้อมกันจึงเกินเพดานไม่ได้
 * ล็อกอินสำเร็จหรือเกิดข้อผิดพลาดที่ไม่ใช่รหัสผิดจะคืนสิทธิ์ที่จองไว้
 * <p>
 * เก็บในหน่วยความจำของเครื่องนี้ รีสตาร์ตแล้วเริ่มนับใหม่ และถ้ารันหลายเครื่องแต่ละเครื่องนับแยกกัน
 * ที่อยู่ที่ใช้คือที่อยู่ของ connection ถ้าอยู่หลัง reverse proxy ต้องตั้ง server.forward-headers-strategy
 */
@Component
public class LoginAttemptLimiter {

    static final int MAX_PER_ACCOUNT = 5;
    static final int MAX_PER_ADDRESS = 20;
    static final Duration WINDOW = Duration.ofMinutes(15);
    /** เกินนี้ล้างรายการหมดอายุ */
    static final int PRUNE_AT = 10_000;
    /** ยังเกินนี้หลังล้าง หยุดนับรายอีเมลชั่วคราว เหลือเพดานรายที่อยู่ เพื่อไม่ให้หน่วยความจำโตไม่จำกัด */
    static final int ACCOUNT_KEYS_CAP = 100_000;

    private record Window(int attempts, Instant startedAt) {
    }

    private final Map<String, Window> windows = new HashMap<>();
    private final Clock clock;

    public LoginAttemptLimiter() {
        this(Clock.systemUTC());
    }

    LoginAttemptLimiter(Clock clock) {
        this.clock = clock;
    }

    /** จองสิทธิ์ลอง 1 ครั้ง ถูกจำกัดอยู่ให้โยน 429 บอกว่าต้องรอกี่นาที (ครั้งที่ถูกปฏิเสธไม่ถูกนับ) */
    public synchronized void reserve(String email, String address) {
        Instant now = clock.instant();
        if (windows.size() > PRUNE_AT) {
            windows.entrySet().removeIf(entry -> expired(entry.getValue(), now));
        }
        String accountKey = accountKey(email, address);
        boolean trackAccount = windows.containsKey(accountKey) || windows.size() < ACCOUNT_KEYS_CAP;
        long wait = Math.max(trackAccount ? remaining(accountKey, MAX_PER_ACCOUNT, now) : 0,
                remaining(addressKey(address), MAX_PER_ADDRESS, now));
        if (wait > 0) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS,
                    "ลองเข้าสู่ระบบผิดหลายครั้ง กรุณารออีกประมาณ " + ((wait + 59) / 60) + " นาที");
        }
        if (trackAccount) {
            add(accountKey, now);
        }
        add(addressKey(address), now);
    }

    /** เข้าสู่ระบบสำเร็จ ล้างการนับของอีเมลนี้จากที่อยู่นี้ และคืนสิทธิ์ของที่อยู่รวม 1 ครั้ง */
    public synchronized void succeeded(String email, String address) {
        windows.remove(accountKey(email, address));
        giveBack(addressKey(address));
    }

    /** ข้อผิดพลาดที่ไม่ใช่รหัสผิด (เช่นฐานข้อมูลล่ม) ไม่ควรนับเป็นการเดารหัส คืนสิทธิ์ที่จองไว้ */
    public synchronized void refund(String email, String address) {
        giveBack(accountKey(email, address));
        giveBack(addressKey(address));
    }

    private void add(String key, Instant now) {
        windows.merge(key, new Window(1, now),
                (old, ignored) -> expired(old, now) ? new Window(1, now)
                        : new Window(old.attempts() + 1, old.startedAt()));
    }

    private void giveBack(String key) {
        Window window = windows.get(key);
        if (window == null) {
            return;
        }
        if (window.attempts() <= 1) {
            windows.remove(key);
        } else {
            windows.put(key, new Window(window.attempts() - 1, window.startedAt()));
        }
    }

    private long remaining(String key, int max, Instant now) {
        Window window = windows.get(key);
        if (window == null || expired(window, now) || window.attempts() < max) {
            return 0;
        }
        return Duration.between(now, window.startedAt().plus(WINDOW)).getSeconds();
    }

    private static boolean expired(Window window, Instant now) {
        return !now.isBefore(window.startedAt().plus(WINDOW));
    }

    private static String accountKey(String email, String address) {
        return "a|" + email + "|" + address;
    }

    private static String addressKey(String address) {
        return "i|" + address;
    }
}
